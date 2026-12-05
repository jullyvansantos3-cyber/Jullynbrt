package com.jullynbr.iptv.network

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.wifi.WifiManager
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.URLDecoder

class QrCodeTransferServer(
    private val port: Int = 8765,
    private val onPayloadReceived: (m3uUrl: String?, xtreamHost: String?, user: String?, pass: String?) -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            try {
                serverSocket = ServerSocket(port)
                while (isActive) {
                    val client = serverSocket?.accept() ?: break
                    launch {
                        client.use { socket ->
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                            val requestLine = reader.readLine() ?: return@use
                            var contentLength = 0
                            var line: String?
                            while (reader.readLine().also { line = it } != null && line!!.isNotEmpty()) {
                                if (line!!.startsWith("Content-Length:", ignoreCase = true)) {
                                    contentLength = line!!.substringAfter(":").trim().toIntOrNull() ?: 0
                                }
                            }

                            if (requestLine.startsWith("POST /submit")) {
                                val bodyChars = CharArray(contentLength)
                                reader.read(bodyChars, 0, contentLength)
                                val params = parseFormBody(String(bodyChars))
                                onPayloadReceived(
                                    params["m3u_url"],
                                    params["xtream_host"],
                                    params["xtream_user"],
                                    params["xtream_pass"]
                                )
                                val okHtml = "<html><body style='background:#07090D;color:#fff;font-family:sans-serif;text-align:center;padding:40px'><h2 style='color:#FF6B00'>jullynbr IPTV</h2><p>Lista enviada com sucesso para a sua TV!</p></body></html>"
                                socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\n\r\n$okHtml").toByteArray())
                            } else {
                                val formHtml = """
                                    <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
                                    <body style="background:#07090D;color:#fff;font-family:sans-serif;padding:20px">
                                      <h2 style="color:#FF6B00">jullynbr • Enviar Lista para TV</h2>
                                      <form method="POST" action="/submit">
                                        <p>URL M3U / M3U8:<br><input name="m3u_url" style="width:100%;padding:10px;margin-top:4px"/></p>
                                        <hr style="border-color:#222">
                                        <p>Ou Xtream Codes Host:<br><input name="xtream_host" placeholder="http://servidor:8080" style="width:100%;padding:10px"/></p>
                                        <p>Usuário:<br><input name="xtream_user" style="width:100%;padding:10px"/></p>
                                        <p>Senha:<br><input name="xtream_pass" type="password" style="width:100%;padding:10px"/></p>
                                        <button type="submit" style="background:#FF6B00;color:#000;font-weight:bold;padding:14px;width:100%;border:none;border-radius:8px">Baixar na TV</button>
                                      </form>
                                    </body></html>
                                """.trimIndent()
                                socket.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\n\r\n$formHtml").toByteArray())
                            }
                        }
                    }
                }
            } catch (_: Exception) { }
        }
    }

    fun stop() {
        job?.cancel()
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
    }

    private fun parseFormBody(body: String): Map<String, String> {
        return body.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            } else null
        }.toMap()
    }

    companion object {
        fun getLocalIpAddress(context: Context): String {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ip = wm.connectionInfo.ipAddress
            return String.format("%d.%d.%d.%d", ip and 0xff, ip shr 8 and 0xff, ip shr 16 and 0xff, ip shr 24 and 0xff)
        }

        fun generateQrBitmap(content: String, sizePx: Int = 360): Bitmap {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            return bmp
        }
    }
}
