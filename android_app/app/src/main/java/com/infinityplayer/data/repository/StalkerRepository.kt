package com.infinityplayer.data.repository

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.StreamType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Cliente Stalker Middleware — equivalente ao stalker_client.py.
 * Autenticação via MAC address.
 */
class StalkerRepository(
    private val portalUrl: String,
    private val mac: String
) {
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val baseUrl = portalUrl.trimEnd('/')
    private var token: String = ""

    /** Obtém token de autenticação do portal Stalker */
    suspend fun authenticate(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$baseUrl/portal.php?action=handshake&type=stb&token=&JsHttpRequest=1-xml"
            val resp = stalkerGet(url)
            val obj = gson.fromJson(resp, JsonObject::class.java)
            token = obj.getAsJsonObject("js")?.get("token")?.asString ?: ""
            if (token.isEmpty()) throw Exception("Token vazio — MAC inválido ou portal incompatível")
            token
        }
    }

    /** Lista canais ao vivo com paginação completa */
    suspend fun getLiveChannels(): Result<List<Channel>> = withContext(Dispatchers.IO) {
        runCatching {
            if (token.isEmpty()) authenticate().getOrThrow()
            val channels = mutableListOf<Channel>()
            var page = 1
            var totalPages = 1
            do {
                val url = "$baseUrl/portal.php?action=get_ordered_list&type=itv&p=$page&JsHttpRequest=1-xml"
                val resp = stalkerGet(url)
                val obj = gson.fromJson(resp, JsonObject::class.java)
                val js = obj.getAsJsonObject("js") ?: break
                val data = js.getAsJsonArray("data") ?: break
                if (page == 1) {
                    val total = js.get("total_items")?.asString?.toIntOrNull() ?: data.size()
                    val perPage = js.get("max_page_items")?.asString?.toIntOrNull()?.coerceAtLeast(1)
                        ?: data.size().coerceAtLeast(1)
                    totalPages = (total + perPage - 1) / perPage
                }
                data.mapIndexedNotNull { idx, el ->
                    val item = el.asJsonObject
                    val id = item.get("id")?.asString ?: return@mapIndexedNotNull null
                    val name = item.get("name")?.asString ?: return@mapIndexedNotNull null
                    val logo = item.get("logo")?.asString ?: ""
                    val cmd = item.get("cmd")?.asString ?: return@mapIndexedNotNull null
                    val group = item.get("genre")?.asString?.ifEmpty { null }
                        ?: item.get("tv_genre_id")?.asString ?: ""
                    val streamUrl = resolveCmd(cmd)
                    Channel(
                        id = id,
                        name = name,
                        url = streamUrl,
                        logo = logo,
                        group = group,
                        number = channels.size + idx + 1,
                        type = StreamType.LIVE
                    )
                }.forEach { channels.add(it) }
                page++
            } while (page <= totalPages && page <= 50)
            channels
        }
    }

    /** Resolve comando Stalker para URL de stream */
    private suspend fun resolveCmd(cmd: String): String {
        if (!cmd.startsWith("ffmpeg ")) return cmd
        val rawUrl = cmd.removePrefix("ffmpeg ").trim()
        // Stalker com autenticação: solicita URL temporária
        return runCatching {
            val url = "$baseUrl/portal.php?action=create_link&type=itv&cmd=" +
                    java.net.URLEncoder.encode(rawUrl, "UTF-8") +
                    "&series=&episode=&cut_id=0&token=$token&JsHttpRequest=1-xml"
            val resp = stalkerGet(url)
            val obj = gson.fromJson(resp, JsonObject::class.java)
            obj.getAsJsonObject("js")?.get("cmd")?.asString ?: rawUrl
        }.getOrDefault(rawUrl)
    }

    private fun stalkerGet(url: String): String {
        val req = Request.Builder()
            .url(url)
            .addHeader("Cookie", "mac=$mac; stb_lang=en; timezone=America/Sao_Paulo")
            .addHeader("X-User-Agent", "Model: MAG250; Link: Ethernet")
            .addHeader("Referer", "$baseUrl/c/")
            .build()
        return client.newCall(req).execute().use { it.body?.string() ?: "" }
    }
}
