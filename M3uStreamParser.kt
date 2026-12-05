package com.jullynbr.iptv.data.parser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class IptvChannel(
    val id: String,
    val title: String,
    val group: String,
    val logoUrl: String?,
    val streamUrl: String,
    val userAgent: String? = null,
    val referer: String? = null
)

object XtreamCodesHelper {
    fun buildM3uPlusUrl(serverUrl: String, username: String, password: String): String {
        val cleanHost = serverUrl.trim().trimEnd('/')
        val userEnc = URLEncoder.encode(username.trim(), "UTF-8")
        val passEnc = URLEncoder.encode(password.trim(), "UTF-8")
        return "$cleanHost/get.php?username=$userEnc&password=$passEnc&type=m3u_plus&output=ts"
    }

    suspend fun downloadAndParseXtream(
        serverUrl: String,
        username: String,
        password: String,
        userAgent: String = "jullynbr-tv/1.0 (AndroidTV)"
    ): List<IptvChannel> = withContext(Dispatchers.IO) {
        val playlistUrl = buildM3uPlusUrl(serverUrl, username, password)
        val conn = (URL(playlistUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 25_000
            setRequestProperty("User-Agent", userAgent)
        }
        conn.inputStream.use { stream ->
            M3uStreamParser.parse(stream)
        }
    }
}

object M3uStreamParser {
    suspend fun parse(inputStream: InputStream): List<IptvChannel> = withContext(Dispatchers.IO) {
        val channels = ArrayList<IptvChannel>(1024)
        BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 16 * 1024).use { reader ->
            var line: String?
            var currentTitle = ""
            var currentGroup = "Geral"
            var currentLogo: String? = null
            var currentUa: String? = null
            var currentReferer: String? = null
            var index = 0

            while (reader.readLine().also { line = it } != null) {
                val trimmed = line!!.trim()
                if (trimmed.isEmpty()) continue

                when {
                    trimmed.startsWith("#EXTINF:") -> {
                        currentLogo = extractAttribute(trimmed, "tvg-logo")
                        currentGroup = extractAttribute(trimmed, "group-title") ?: "TV ao Vivo"
                        val commaIdx = trimmed.lastIndexOf(',')
                        currentTitle = if (commaIdx != -1 && commaIdx < trimmed.length - 1) {
                            trimmed.substring(commaIdx + 1).trim()
                        } else {
                            "Canal ${index + 1}"
                        }
                    }
                    trimmed.startsWith("#EXTVLCOPT:http-user-agent=") -> currentUa = trimmed.substringAfter("=")
                    trimmed.startsWith("#EXTVLCOPT:http-referrer=") -> currentReferer = trimmed.substringAfter("=")
                    !trimmed.startsWith("#") -> {
                        channels.add(
                            IptvChannel(
                                id = "ch_${index++}",
                                title = currentTitle.ifEmpty { "Stream $index" },
                                group = currentGroup,
                                logoUrl = currentLogo,
                                streamUrl = trimmed,
                                userAgent = currentUa,
                                referer = currentReferer
                            )
                        )
                        currentTitle = ""
                        currentLogo = null
                        currentUa = null
                        currentReferer = null
                    }
                }
            }
        }
        channels
    }

    private fun extractAttribute(line: String, key: String): String? {
        val token = "$key=\""
        val start = line.indexOf(token)
        if (start == -1) return null
        val valueStart = start + token.length
        val end = line.indexOf('"', valueStart)
        return if (end > valueStart) line.substring(valueStart, end) else null
    }
}
