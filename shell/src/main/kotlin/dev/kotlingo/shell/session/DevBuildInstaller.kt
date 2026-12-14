package dev.kotlingo.shell.session

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.protocol.DevBuildStatus
import dev.kotlingo.protocol.PhoneBuild
import dev.kotlingo.protocol.ProtocolJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Asks the dev server on the PC for one of the app's builds ([build]: development or preview) and
 * installs it on this phone, or shares it.
 * Android shows its own install prompt, and the first time asks to allow installs from Kotlin Go.
 * Kotlin Go from Google Play can't install apps itself (Play allows that only to app stores and the
 * like): there the phone's browser downloads the APK and installs it.
 */
class DevBuildInstaller(
    private val context: Context,
    private val http: OkHttpClient,
    private val server: ServerAddress,
    private val build: PhoneBuild,
) {

    /** Whether this Kotlin Go may install apps: the GitHub build may, the Play build can't. */
    val installsItself: Boolean = context.packageManager
        .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        .requestedPermissions.orEmpty().contains(Manifest.permission.REQUEST_INSTALL_PACKAGES)

    /** Hands the APK's link to the browser, which saves it in Downloads and offers to install it. */
    fun openInBrowser() {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(server.buildApkUrl(build).toString())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Offers the downloaded [apk] to other apps (WhatsApp, Drive, Nearby Share…), named [name]. */
    fun share(apk: File, name: String) {
        val named = File(apk.parentFile, "$name.apk").also { apk.copyTo(it, overwrite = true) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", named)
        val send = Intent(Intent.ACTION_SEND)
            .setType(APK_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share $name").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    suspend fun status(): DevBuildStatus = call(Request.Builder().url(server.buildUrl(build)).build())

    /** Starts the build on the PC; it goes on without the phone. */
    suspend fun start(): DevBuildStatus = call(Request.Builder().url(server.buildUrl(build)).post(ByteArray(0).toRequestBody()).build())

    /** Stops the build on the PC, for one asked for by mistake. */
    suspend fun stop(): DevBuildStatus = try {
        call(Request.Builder().url(server.buildUrl(build)).delete().build())
    } catch (e: HttpException) {
        // Dev servers before 0.3.2 have no way to stop one.
        if (e.code == HTTP_METHOD_NOT_ALLOWED) throw IOException("Update kotlingo on your PC to stop builds from the phone") else throw e
    }

    /** Downloads the APK, telling [progress] the share done from 0 to 1. */
    suspend fun download(progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val file = File(File(context.cacheDir, "builds").apply { mkdirs() }, "${build.id}-build.apk")
        http.newCall(Request.Builder().url(server.buildApkUrl(build)).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("The dev server has no ${build.id} build to send (HTTP ${response.code})")
            val body = response.body ?: throw IOException("The dev server sent no ${build.id} build")
            val total = body.contentLength().takeIf { it > 0 }
            body.byteStream().use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total != null) progress(done.toFloat() / total)
                    }
                }
            }
        }
        file
    }

    /** Installs [apk], after Android's prompt. */
    suspend fun install(apk: File): Result = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val sessionId = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        installer.openSession(sessionId).use { session ->
            session.openWrite("app.apk", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            withContext(Dispatchers.Main) { commit(session) }
        }
    }

    sealed interface Result {
        data class Installed(val packageName: String?) : Result
        data class NotInstalled(val reason: String) : Result
    }

    /** Commits [session] and waits for the outcome, showing Android's prompt when it asks for one. */
    private suspend fun commit(session: PackageInstaller.Session): Result = suspendCancellableCoroutine { done ->
        val action = "${context.packageName}.DEVELOPMENT_BUILD_INSTALLED"
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(received: Context, intent: Intent) {
                when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        @Suppress("DEPRECATION") // getParcelableExtra(String, Class) is Android 13 and later only.
                        val prompt = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                        context.startActivity(prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                    else -> {
                        context.unregisterReceiver(this)
                        val result = if (status == PackageInstaller.STATUS_SUCCESS) {
                            Result.Installed(intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME))
                        } else {
                            Result.NotInstalled(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android did not install it")
                        }
                        if (done.isActive) done.resume(result)
                    }
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        // Mutable: the installer adds the outcome to it.
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val callback = PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName), flags or PendingIntent.FLAG_UPDATE_CURRENT)
        session.commit(callback.intentSender)
        done.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
    }

    private suspend fun call(request: Request): DevBuildStatus = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw HttpException(response.code)
            ProtocolJson.decodeFromString(DevBuildStatus.serializer(), response.body?.string().orEmpty())
        }
    }
}

/** A dev server's answer other than success. */
private class HttpException(val code: Int) : IOException("The dev server answered HTTP $code")

private const val HTTP_METHOD_NOT_ALLOWED = 405

/** How Android knows an APK file. */
private const val APK_TYPE = "application/vnd.android.package-archive"
