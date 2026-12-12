package dev.kotlingo.devserver.setup

import dev.kotlingo.devserver.Console
import org.w3c.dom.Element
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.outputStream
import kotlin.io.path.writeLines

/**
 * Installs what Kotlin Go needs from the Android SDK into [sdkRoot], with nothing set up by hand:
 * Google's command-line tools (downloaded and checked against Google's checksum), then
 * platform-tools and [packages]. The user accepts the SDK licence first, in the terminal; nothing is
 * installed without that.
 */
class SdkSetup(private val sdkRoot: Path, private val packages: List<String>) {

    /** True when every package is installed. */
    fun run(): Boolean {
        Console.info("Setting up the Android SDK in $sdkRoot")
        if (!userAcceptsLicence()) return false
        sdkRoot.createDirectories()
        if (!sdkManager.exists()) installCommandLineTools()
        return installPackages(listOf("platform-tools") + packages)
    }

    private val toolsFolder: Path get() = sdkRoot.resolve("cmdline-tools/latest")
    private val sdkManager: Path get() = toolsFolder.resolve(if (isWindows) "bin/sdkmanager.bat" else "bin/sdkmanager")

    @OptIn(kotlin.io.path.ExperimentalPathApi::class)
    private fun installCommandLineTools() {
        val archive = latestCommandLineTools()
        Console.info("Downloading Android command-line tools (${archive.size / 1_000_000} MB)…")
        val zip = Files.createTempFile("kotlingo-cmdline-tools", ".zip")
        val unpacked = Files.createTempDirectory("kotlingo-cmdline-tools")
        try {
            download(REPOSITORY + archive.url, zip, archive.size)
            check(sha1(zip) == archive.sha1) { "The command-line tools download is damaged (checksum mismatch). Run kotlingo setup again" }
            unzip(zip, unpacked)
            // The archive holds one cmdline-tools folder; sdkmanager expects it at cmdline-tools/latest.
            toolsFolder.parent.createDirectories()
            if (toolsFolder.exists()) toolsFolder.deleteRecursively()
            Files.move(unpacked.resolve("cmdline-tools"), toolsFolder, StandardCopyOption.ATOMIC_MOVE)
            if (!isWindows) toolsFolder.resolve("bin").listDirectoryEntries().forEach { it.toFile().setExecutable(true) }
            Console.success("Command-line tools installed")
        } finally {
            Files.deleteIfExists(zip)
            unpacked.deleteRecursively()
        }
    }

    private fun installPackages(packages: List<String>): Boolean {
        Console.info("Installing ${packages.joinToString()}…")
        // Newer tools come with Google's `android` command; older ones only with sdkmanager.
        val android = toolsFolder.resolve(if (isWindows) "bin/android.exe" else "bin/android")
        // A package file for sdkmanager, since Windows' cmd would split names like platforms;android-37.2 at the semicolon.
        val list = Files.createTempFile("kotlingo-sdk-packages", ".txt").apply { writeLines(packages) }
        try {
            val command = if (android.exists()) {
                listOf(android.toString(), "--no-metrics", "--sdk=$sdkRoot", "sdk", "install") + packages
            } else {
                listOf(sdkManager.toString(), "--sdk_root=$sdkRoot", "--package_file=$list")
            }
            val process = ProcessBuilder(command)
                .inheritIO()
                // sdkmanager is a Java program: run it with the Java running kotlingo (bundled with it, or the user's).
                .apply { environment()["JAVA_HOME"] = System.getProperty("java.home") }
                .start()
            val installed = process.waitFor() == 0 && packages.all { sdkRoot.resolve(it.replace(';', '/')).isDirectory() }
            if (installed) Console.success("Android SDK ready") else Console.error("The Android SDK is not complete: run kotlingo setup to try again")
            return installed
        } finally {
            Files.deleteIfExists(list)
        }
    }

    /**
     * Google's tools no longer always ask before accepting the SDK licence, so Kotlin Go asks itself,
     * and installs nothing unless the user types y.
     */
    private fun userAcceptsLicence(): Boolean {
        val console = System.console()
        if (console == null) {
            Console.error("Installing the Android SDK needs you to accept its licence: run kotlingo setup in a terminal")
            return false
        }
        Console.raw(
            "\n  Installing the Android SDK means accepting Google's Android Software Development Kit License Agreement:\n" +
                "    $LICENCE_URL\n",
        )
        val answer = console.readLine("  Do you accept it? Type y to accept, anything else to stop: ")?.trim()
        if (answer.equals("y", ignoreCase = true) || answer.equals("yes", ignoreCase = true)) return true
        Console.error("Not accepted, so nothing was installed")
        return false
    }

    private class Archive(val url: String, val size: Long, val sha1: String)

    /** The newest stable command-line tools for this computer, from Google's SDK repository index. */
    private fun latestCommandLineTools(): Archive {
        val index = http.send(HttpRequest.newBuilder(URI(REPOSITORY + "repository2-3.xml")).build(), HttpResponse.BodyHandlers.ofInputStream())
        check(index.statusCode() == 200) { "Could not read Google's SDK repository (HTTP ${index.statusCode()})" }
        val document = index.body().use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val packages = document.getElementsByTagName("remotePackage")
        val tools = (0 until packages.length).map { packages.item(it) as Element }
            .single { it.getAttribute("path") == "cmdline-tools;latest" }
        val archives = tools.getElementsByTagName("archive")
        return (0 until archives.length).map { archives.item(it) as Element }
            .first { archive ->
                archive.text("host-os") == hostOs && archive.text("host-arch").let { it == null || it == hostArch }
            }
            .let { archive ->
                Archive(
                    url = archive.text("url")!!,
                    size = archive.text("size")!!.toLong(),
                    sha1 = archive.text("checksum")!!,
                )
            }
    }

    private fun download(url: String, target: Path, size: Long) {
        val response = http.send(HttpRequest.newBuilder(URI(url)).build(), HttpResponse.BodyHandlers.ofInputStream())
        check(response.statusCode() == 200) { "Download failed (HTTP ${response.statusCode()}): $url" }
        var done = 0L
        var shown = -1L
        response.body().use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = input.read(buffer).takeIf { it >= 0 } ?: break
                    output.write(buffer, 0, read)
                    done += read
                    val percent = done * 100 / size
                    if (percent / 5 != shown / 5) {
                        shown = percent
                        Console.progress("Downloading… $percent%")
                    }
                }
            }
        }
        Console.progress(null)
    }

    private fun unzip(zip: Path, into: Path) {
        val root = into.toAbsolutePath().normalize()
        ZipInputStream(zip.inputStream().buffered()).use { entries ->
            generateSequence { entries.nextEntry }.forEach { entry ->
                val target = root.resolve(entry.name).normalize()
                check(target.startsWith(root)) { "Unexpected path in the command-line tools archive: ${entry.name}" }
                if (entry.isDirectory) {
                    target.createDirectories()
                } else {
                    target.parent.createDirectories()
                    target.outputStream().use(entries::copyTo)
                }
            }
        }
    }

    private fun sha1(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it >= 0 } ?: break)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun Element.text(tag: String): String? = getElementsByTagName(tag).item(0)?.textContent?.trim()

    private companion object {
        const val REPOSITORY = "https://dl.google.com/android/repository/"
        const val LICENCE_URL = "https://developer.android.com/studio/terms"
        val http: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()
        val os: String = System.getProperty("os.name")
        val isWindows = os.startsWith("Windows")
        val hostOs = when {
            isWindows -> "windows"
            os.startsWith("Mac") -> "macosx"
            else -> "linux"
        }
        val hostArch = if (System.getProperty("os.arch") in setOf("aarch64", "arm64")) "aarch64" else "x64"
    }
}
