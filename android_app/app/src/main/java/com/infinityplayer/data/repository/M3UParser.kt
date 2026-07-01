package com.infinityplayer.data.repository

import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.StreamType
import com.infinityplayer.data.model.VodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.UUID

/**
 * Parser M3U/M3U8 — equivalente ao m3u_parser.py.
 * Suporta URLs remotas e conteúdo em string.
 */
class M3UParser {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /** Baixa e faz parse de uma URL M3U */
    suspend fun parseUrl(url: String): Result<List<Channel>> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).build()
            val body = httpClient.newCall(request).execute().use { it.body?.string() ?: "" }
            parseContent(body)
        }
    }

    /** Faz parse de conteúdo M3U em string */
    fun parseContent(content: String): List<Channel> {
        val lines = content.trimStart('\uFEFF').lines()
        if (lines.isEmpty() || !lines[0].trim().startsWith("#EXTM3U")) return emptyList()

        val channels = mutableListOf<Channel>()
        var i = 1
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.startsWith("#EXTINF")) {
                val meta = parseExtinf(line)
                // Próxima linha não-vazia é a URL
                var urlLine = ""
                var j = i + 1
                while (j < lines.size) {
                    val candidate = lines[j].trim()
                    if (candidate.isNotEmpty() && !candidate.startsWith("#")) {
                        urlLine = candidate
                        i = j
                        break
                    }
                    j++
                }
                if (urlLine.isNotEmpty()) {
                    channels.add(
                        Channel(
                            id = UUID.randomUUID().toString(),
                            name = meta["name"] ?: "Canal",
                            url = urlLine,
                            logo = meta["tvg-logo"] ?: "",
                            group = meta["group-title"] ?: "",
                            epgId = meta["tvg-id"] ?: "",
                            type = detectType(meta["group-title"] ?: "")
                        )
                    )
                }
            }
            i++
        }
        return channels
    }

    /** Parse de linha #EXTINF:-1 tvg-id="..." tvg-logo="..." group-title="..." ,Nome */
    private fun parseExtinf(line: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        // Extrai atributos chave="valor"
        val attrRegex = Regex("""([\w-]+)="([^"]*?)"""")
        attrRegex.findAll(line).forEach { m ->
            result[m.groupValues[1].lowercase()] = m.groupValues[2]
        }
        // Nome do canal (após a última vírgula)
        val commaIdx = line.lastIndexOf(',')
        if (commaIdx >= 0 && commaIdx < line.length - 1) {
            result["name"] = line.substring(commaIdx + 1).trim()
        }
        return result
    }

    private fun detectType(group: String): StreamType {
        val g = group.lowercase()
        return when {
            g.contains("filme") || g.contains("movie") || g.contains("vod") || g.contains("cinema") -> StreamType.MOVIE
            g.contains("serie") || g.contains("séri") || g.contains("seri") -> StreamType.SERIES
            else -> StreamType.LIVE
        }
    }

    /** Converte lista de Channel em VodItem baseado no grupo */
    fun toVodItems(channels: List<Channel>): List<VodItem> {
        return channels.filter { it.type == StreamType.MOVIE }.map {
            VodItem(
                id = it.id,
                name = it.name,
                url = it.url,
                poster = it.logo,
                genre = it.group,
                type = StreamType.MOVIE
            )
        }
    }
}
