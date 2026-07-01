package com.infinityplayer.data.model

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** Tipo de conteúdo (espelho do app Kivy) */
enum class StreamType { LIVE, MOVIE, SERIES, SERIES_EPISODE }

/** Protocolo de conexão do perfil */
enum class ProfileType { M3U, XTREAM, STALKER }

/** Canal ao vivo */
@Parcelize
data class Channel(
    val id: String,
    val name: String,
    val url: String,
    val logo: String = "",
    val group: String = "",
    val epgId: String = "",
    val number: Int = 0,
    val type: StreamType = StreamType.LIVE
) : Parcelable

/** Filme ou Série */
@Parcelize
data class VodItem(
    val id: String,
    val name: String,
    val url: String,
    val poster: String = "",
    val genre: String = "",
    val rating: String = "",
    val year: String = "",
    val plot: String = "",
    val director: String = "",
    val actors: String = "",
    val duration: String = "",
    val type: StreamType = StreamType.MOVIE
) : Parcelable

/** Série com temporadas */
@Parcelize
data class Series(
    val id: String,
    val name: String,
    val poster: String = "",
    val genre: String = "",
    val rating: String = "",
    val year: String = "",
    val plot: String = "",
    val seasons: List<Season> = emptyList()
) : Parcelable

@Parcelize
data class Season(
    val number: Int,
    val episodes: List<Episode> = emptyList()
) : Parcelable

@Parcelize
data class Episode(
    val id: String,
    val title: String,
    val url: String,
    val season: Int,
    val episode: Int,
    val duration: String = "",
    val plot: String = ""
) : Parcelable

/** Programa do EPG */
data class EpgProgram(
    val channelId: String,
    val title: String,
    val start: Long,  // epoch seconds
    val stop: Long,
    val description: String = ""
) {
    val isLive: Boolean
        get() {
            val now = System.currentTimeMillis() / 1000
            return now in start..stop
        }
    val progressPercent: Int
        get() {
            val now = System.currentTimeMillis() / 1000
            if (now < start || stop <= start) return 0
            return ((now - start) * 100 / (stop - start)).toInt().coerceIn(0, 100)
        }
}

/** Perfil de conexão salvo */
data class Profile(
    val id: String,
    val name: String,
    val type: ProfileType,
    // M3U
    val m3uUrl: String = "",
    // Xtream
    val xtreamServer: String = "",
    val xtreamUser: String = "",
    val xtreamPass: String = "",
    // Stalker
    val stalkerPortal: String = "",
    val stalkerMac: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** Item do histórico de reprodução */
data class HistoryEntry(
    val contentId: String,
    val contentType: StreamType,
    val name: String,
    val url: String,
    val logo: String = "",
    val watchedAt: Long = System.currentTimeMillis(),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

/** Item dos favoritos */
data class FavoriteEntry(
    val contentId: String,
    val contentType: StreamType,
    val name: String,
    val url: String,
    val logo: String = "",
    val group: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val watchCount: Int = 0
)
