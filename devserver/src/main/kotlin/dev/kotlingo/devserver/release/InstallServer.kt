package dev.kotlingo.devserver.release

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.server.TerminalQr
import dev.kotlingo.devserver.server.lanAddresses
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.nio.file.Path
import kotlin.io.path.fileSize
import kotlin.io.path.name

/**
 * Serves a built APK on the local network behind a QR code: the phone's camera opens a page with
 * an Install button. No cable, no USB debugging, no app store.
 */
class InstallServer(private val apk: Path, private val appName: String, private val port: Int) {

    fun run() {
        val address = lanAddresses().firstOrNull()
            ?: return Console.error("No local network found to share the APK on; copy ${apk.name} to the phone instead.")
        val page = "http://${address.ip}:$port/"
        Console.raw(
            buildString {
                appendLine()
                append(TerminalQr.render(page, Console.unicode))
                appendLine()
                appendLine("  Scan with the phone's camera to download and install ${apk.name}, or open $page")
                appendLine("  on a phone on the same Wi-Fi. Android asks once to allow installs from the browser.")
                appendLine("  Press Ctrl+C to stop sharing.")
            },
        )
        embeddedServer(CIO, port = port, host = "0.0.0.0") {
            routing {
                get("/") { call.respondText(page(), ContentType.Text.Html) }
                get("/${apk.name}") {
                    Console.info("A phone is downloading ${apk.name}")
                    call.response.header(HttpHeaders.ContentDisposition, ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, apk.name).toString())
                    call.respondFile(apk.toFile())
                }
            }
        }.start(wait = true)
    }

    private fun page() = """
        <!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>Install $appName</title>
        <style>
          body{margin:0;font-family:system-ui,sans-serif;background:#0f0f11;color:#ededf0;display:grid;place-items:center;min-height:100vh}
          main{max-width:360px;padding:32px;text-align:center}
          .mark{width:72px;height:72px;border-radius:20px;margin:0 auto 20px;background:#7f52ff}
          h1{font-size:24px;margin:0 0 8px} p{color:#a3a2ac;line-height:1.5}
          a{display:block;margin-top:24px;padding:16px;border-radius:16px;background:#7f52ff;color:#fff;text-decoration:none;font-weight:600}
        </style></head><body><main>
          <div class="mark"></div>
          <h1>$appName</h1>
          <p>${apk.name} · ${apk.fileSize() / 1024 / 1024} MB<br>Built with Kotlin Go</p>
          <a href="/${apk.name}">Download and install</a>
          <p>Open the downloaded file and allow installs from your browser if Android asks.</p>
        </main></body></html>
    """.trimIndent()
}
