package com.infinityplayer.data.repository

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import java.io.StringReader
import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.Episode
import com.infinityplayer.data.model.Series
import com.infinityplayer.data.model.StreamType
import com.infinityplayer.data.model.VodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Repositório para API Xtream Codes — equivalente ao xtream_client.py.
 * Suporta: live streams, VOD (filmes), séries.
 */
class XtreamRepository(
    private val server: String,
    private val username: String,
    private val password: String
) {
    private val gson = GsonBuilder().setLenient().create()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * URL base normalizada.
     * - Adiciona esquema http:// se ausente.
     * - Se a URL contiver query params (ex.: URL M3U colada pelo usuário), extrai
     *   apenas scheme://host:porta descartando path e query.
     * - Caso contrário preserva qualquer subpath definido pelo provedor.
     */
    private val baseUrl: String = run {
        val raw = server.trim()
        val withScheme = if (!raw.startsWith("http://") && !raw.startsWith("https://"))
            "http://$raw" else raw
        if (withScheme.contains('?')) {
            // URL completa colada (ex.: .../get.php?username=...) — extrai só base
            runCatching {
                val uri = java.net.URI(withScheme)
                val port = if (uri.port > 0) ":${uri.port}" else ""
                "${uri.scheme}://${uri.host}$port"
            }.getOrDefault(withScheme.substringBefore('?').trimEnd('/'))
        } else {
            // Preserva subpath; remove apenas barra final
            withScheme.trimEnd('/')
        }
    }

    /** Endpoint de API */
    private fun apiUrl(action: String) =
        "$baseUrl/player_api.php?username=$username&password=$password&action=$action"

    private fun streamUrl(type: String, id: String, ext: String = "ts") =
        "$baseUrl/$type/$username/$password/$id.$ext"

    /**
     * Autentica e retorna info do usuário.
     * Tenta player_api.php primeiro; se não existir (ex.: provedor que só
     * suporta M3U), valida via endpoint get.php.
     */
    suspend fun authenticate(): Result<JsonObject> = withContext(Dispatchers.IO) {
        val apiResult = runCatching {
            val url = "$baseUrl/player_api.php?username=$username&password=$password"
            val resp = get(url)
            gson.fromJson(resp, JsonObject::class.java)
        }
        if (apiResult.isSuccess) return@withContext apiResult

        // Fallback: verifica se o endpoint M3U responde (provedores sem player_api.php)
        runCatching {
            val m3uUrl = "$baseUrl/get.php?username=$username&password=$password&type=m3u_plus&output=ts"
            val resp = get(m3uUrl)
            if (resp.trimStart().startsWith("#EXTM3U")) {
                JsonObject() // credenciais válidas — retorna objeto vazio como confirmação
            } else {
                throw Exception("Credenciais inválidas ou servidor não reconhecido")
            }
        }
    }

    /** Lista categorias de lives */
    suspend fun getLiveCategories(): Result<List<Category>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = get(apiUrl("get_live_categories"))
            val type = object : TypeToken<List<Category>>() {}.type
            parseJsonArray(resp, type)
        }
    }

    /**
     * Lista canais ao vivo.
     * Tenta a API Xtream (player_api.php) primeiro. Se o endpoint não existir
     * ou retornar erro (muitos provedores só expõem o endpoint M3U), faz
     * fallback automático para /get.php?...&type=m3u_plus.
     */
    suspend fun getLiveChannels(categoryId: String? = null): Result<List<Channel>> =
        withContext(Dispatchers.IO) {
            val apiResult = runCatching {
                // Busca categorias para resolver IDs em nomes legíveis
                val catMap: Map<String, String> = runCatching {
                    val resp = get(apiUrl("get_live_categories"))
                    val type = object : TypeToken<List<Category>>() {}.type
                    val cats: List<Category> = parseJsonArray(resp, type)
                    cats.associate { it.category_id to it.category_name }
                }.getOrDefault(emptyMap())

                val url = if (categoryId != null)
                    "${apiUrl("get_live_streams")}&category_id=$categoryId"
                else apiUrl("get_live_streams")
                val resp = get(url)
                val type = object : TypeToken<List<XtreamStream>>() {}.type
                val streams: List<XtreamStream> = parseJsonArray(resp, type)
                streams.filter { it.stream_id > 0 }.map { stream ->
                    stream.toChannel(baseUrl, username, password).let { ch ->
                        ch.copy(group = catMap[stream.category_id] ?: ch.group)
                    }
                }
            }
            if (apiResult.isSuccess) return@withContext apiResult

            // Fallback: carrega via endpoint M3U
            M3UParser().parseUrl(
                "$baseUrl/get.php?username=$username&password=$password&type=m3u_plus&output=ts"
            )
        }

    /** Lista categorias VOD */
    suspend fun getVodCategories(): Result<List<Category>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = get(apiUrl("get_vod_categories"))
            val type = object : TypeToken<List<Category>>() {}.type
            parseJsonArray(resp, type)
        }
    }

    /** Lista filmes de uma categoria */
    suspend fun getVodStreams(categoryId: String? = null): Result<List<VodItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val catMap: Map<String, String> = runCatching {
                    val resp = get(apiUrl("get_vod_categories"))
                    val type = object : TypeToken<List<Category>>() {}.type
                    val cats: List<Category> = parseJsonArray(resp, type)
                    cats.associate { it.category_id to it.category_name }
                }.getOrDefault(emptyMap())

                val url = if (categoryId != null)
                    "${apiUrl("get_vod_streams")}&category_id=$categoryId"
                else apiUrl("get_vod_streams")
                val resp = get(url)
                val type = object : TypeToken<List<XtreamVod>>() {}.type
                val vods: List<XtreamVod> = parseJsonArray(resp, type)
                vods.filter { it.stream_id > 0 }.map { vod ->
                    vod.toVodItem(baseUrl, username, password).let { item ->
                        item.copy(genre = catMap[vod.category_id] ?: item.genre)
                    }
                }
            }
        }

    /** Lista categorias de séries */
    suspend fun getSeriesCategories(): Result<List<Category>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = get(apiUrl("get_series_categories"))
            val type = object : TypeToken<List<Category>>() {}.type
            parseJsonArray(resp, type)
        }
    }

    /** Lista séries de uma categoria */
    suspend fun getSeries(categoryId: String? = null): Result<List<VodItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val catMap: Map<String, String> = runCatching {
                    val resp = get(apiUrl("get_series_categories"))
                    val type = object : TypeToken<List<Category>>() {}.type
                    val cats: List<Category> = parseJsonArray(resp, type)
                    cats.associate { it.category_id to it.category_name }
                }.getOrDefault(emptyMap())

                val url = if (categoryId != null)
                    "${apiUrl("get_series")}&category_id=$categoryId"
                else apiUrl("get_series")
                val resp = get(url)
                val type = object : TypeToken<List<XtreamSeries>>() {}.type
                val series: List<XtreamSeries> = parseJsonArray(resp, type)
                series.filter { it.series_id > 0 }.map { s ->
                    s.toVodItem().let { item ->
                        item.copy(genre = catMap[s.category_id] ?: item.genre)
                    }
                }
            }
        }

    /** Carrega episódios de uma série Xtream */
    suspend fun getSeriesEpisodes(seriesId: String): Result<List<Episode>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = get("$baseUrl/player_api.php?username=$username&password=$password&action=get_series_info&series_id=$seriesId")
            val obj = lenientParse(resp)
            if (!obj.isJsonObject) return@runCatching emptyList()
            val episodesMap = obj.asJsonObject.getAsJsonObject("episodes") ?: return@runCatching emptyList()
            val result = mutableListOf<Episode>()
            for ((seasonKey, seasonArr) in episodesMap.entrySet()) {
                if (!seasonArr.isJsonArray) continue
                val seasonNum = seasonKey.toIntOrNull() ?: continue
                for (epEl in seasonArr.asJsonArray) {
                    if (!epEl.isJsonObject) continue
                    val ep = epEl.asJsonObject
                    val epId = ep.get("id")?.asString ?: continue
                    val ext = ep.get("container_extension")?.asString?.takeIf { it.isNotEmpty() } ?: "mkv"
                    val info = ep.getAsJsonObject("info")
                    result.add(Episode(
                        id = epId,
                        title = ep.get("title")?.asString ?: "Episódio $epId",
                        url = "$baseUrl/series/$username/$password/$epId.$ext",
                        season = seasonNum,
                        episode = ep.get("episode_num")?.asInt ?: 0,
                        duration = info?.get("duration")?.asString ?: "",
                        plot = info?.get("plot")?.asString ?: ""
                    ))
                }
            }
            result.sortedWith(compareBy({ it.season }, { it.episode }))
        }
    }

    private fun get(url: String): String {
        val req = Request.Builder().url(url).build()
        return client.newCall(req).execute().use { resp ->
            val code = resp.code
            val body = resp.body?.string() ?: throw Exception("Resposta vazia")
            if (!resp.isSuccessful) throw Exception("HTTP $code em $url")
            // Remove BOM e espaços iniciais que causam MalformedJsonException
            body.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
        }
    }

    /** Parseia JSON com leitor leniente (aceita JSON levemente malformado). */
    private fun lenientParse(json: String): JsonElement {
        val reader = JsonReader(StringReader(json))
        reader.isLenient = true
        return JsonParser.parseReader(reader)
    }

    /**
     * Parseia a resposta como lista, lançando erro descritivo se o servidor
     * retornar string/booleano (ex.: "false") em vez de um array JSON.
     */
    private fun <T> parseJsonArray(resp: String, type: java.lang.reflect.Type): List<T> {
        val element = lenientParse(resp)
        return when {
            element.isJsonArray -> gson.fromJson(element, type)
            element.isJsonNull -> emptyList()
            element.isJsonObject -> {
                // Alguns servidores retornam {"user_info":...} em vez do array quando há erro
                val msg = element.asJsonObject.get("message")?.asString
                    ?: element.asJsonObject.get("error")?.asString
                    ?: "Resposta inesperada do servidor (objeto JSON)"
                throw Exception(msg)
            }
            else -> {
                // JsonPrimitive — tipicamente "false" indicando credenciais inválidas
                val value = element.asString
                throw Exception("Servidor retornou resposta inválida: $value")
            }
        }
    }

    // ─── DTOs internos ──────────────────────────────────────────────────────

    data class Category(val category_id: String = "", val category_name: String = "")

    data class XtreamStream(
        val stream_id: Int = 0,
        val name: String? = null,
        val stream_icon: String? = null,
        val epg_channel_id: String? = null,
        val category_id: String? = null,
        val num: Int = 0
    ) {
        fun toChannel(baseUrl: String, user: String, pass: String): Channel = Channel(
            id = stream_id.toString(),
            name = name ?: "",
            url = "$baseUrl/live/$user/$pass/$stream_id.ts",
            logo = stream_icon ?: "",
            group = category_id ?: "",
            epgId = epg_channel_id ?: "",
            number = num,
            type = StreamType.LIVE
        )
    }

    data class XtreamVod(
        val stream_id: Int = 0,
        val name: String? = null,
        val stream_icon: String? = null,
        val category_id: String? = null,
        val rating: String? = null,
        val year: String? = null,
        val plot: String? = null,
        val director: String? = null,
        val cast: String? = null,
        val container_extension: String? = null
    ) {
        fun toVodItem(baseUrl: String, user: String, pass: String): VodItem = VodItem(
            id = stream_id.toString(),
            name = name ?: "",
            url = "$baseUrl/movie/$user/$pass/$stream_id.${container_extension?.takeIf { it.isNotEmpty() } ?: "mp4"}",
            poster = stream_icon ?: "",
            genre = category_id ?: "",
            rating = rating ?: "",
            year = year ?: "",
            plot = plot ?: "",
            director = director ?: "",
            actors = cast ?: "",
            type = StreamType.MOVIE
        )
    }

    data class XtreamSeries(
        val series_id: Int = 0,
        val name: String? = null,
        val cover: String? = null,
        val category_id: String? = null,
        val rating: String? = null,
        val release_date: String? = null,
        val plot: String? = null
    ) {
        fun toVodItem(): VodItem = VodItem(
            id = series_id.toString(),
            name = name ?: "",
            url = "",
            poster = cover ?: "",
            genre = category_id ?: "",
            rating = rating ?: "",
            year = (release_date ?: "").take(4),
            plot = plot ?: "",
            type = StreamType.SERIES
        )
    }
}
