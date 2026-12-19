package app.sarau.playback

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Pure Kotlin media-ID codec and pagination helper for Android Auto browse trees.
 * Uses UTF-8 URL encoding so IDs/genres with colons, slashes, spaces, or accents
 * round-trip without ambiguity.
 */
object SarauAutoIds {
    sealed class AutoNode {
        data object Root : AutoNode()
        data object Recent : AutoNode()
        data object TabHome : AutoNode()
        data object TabAlbums : AutoNode()
        data object TabArtists : AutoNode()
        data object TabGenres : AutoNode()
        data class Album(val id: String) : AutoNode()
        data class Artist(val id: String) : AutoNode()
        data class Genre(val name: String) : AutoNode()
        data class PlayAlbumTrack(val albumId: String, val trackIndex: Int) : AutoNode()
        data class PlayMix(
            val kind: String,
            val arg: String? = null,
            val mode: String? = null,
        ) : AutoNode()
        data class PlaySearchTrack(val trackId: String) : AutoNode()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun dec(value: String): String = URLDecoder.decode(value, "UTF-8")

    fun encode(node: AutoNode): String = when (node) {
        AutoNode.Root -> "root"
        AutoNode.Recent -> "recent"
        AutoNode.TabHome -> "tab:home"
        AutoNode.TabAlbums -> "tab:albums"
        AutoNode.TabArtists -> "tab:artists"
        AutoNode.TabGenres -> "tab:genres"
        is AutoNode.Album -> "album:${enc(node.id)}"
        is AutoNode.Artist -> "artist:${enc(node.id)}"
        is AutoNode.Genre -> "genre:${enc(node.name)}"
        is AutoNode.PlayAlbumTrack -> "play:album:${enc(node.albumId)}:${node.trackIndex.coerceAtLeast(0)}"
        is AutoNode.PlayMix -> when {
            node.kind == "artist" && !node.arg.isNullOrEmpty() -> "play:mix:artist:${enc(node.arg)}"
            node.kind == "genre" && !node.arg.isNullOrEmpty() && node.mode == "albums" ->
                "play:mix:genre_albums:${enc(node.arg)}"
            node.kind == "genre" && !node.arg.isNullOrEmpty() ->
                "play:mix:genre_tracks:${enc(node.arg)}"
            else -> "play:mix:${enc(node.kind)}"
        }
        is AutoNode.PlaySearchTrack -> "play:search_track:${enc(node.trackId)}"
    }

    fun parse(mediaId: String): AutoNode? {
        if (mediaId.isBlank()) return null
        return when (mediaId) {
            "root" -> AutoNode.Root
            "recent" -> AutoNode.Recent
            "tab:home" -> AutoNode.TabHome
            "tab:albums" -> AutoNode.TabAlbums
            "tab:artists" -> AutoNode.TabArtists
            "tab:genres" -> AutoNode.TabGenres
            else -> {
                val parts = mediaId.split(":")
                when {
                    parts.size == 2 && parts[0] == "album" ->
                        runCatching { AutoNode.Album(dec(parts[1])) }.getOrNull()
                    parts.size == 2 && parts[0] == "artist" ->
                        runCatching { AutoNode.Artist(dec(parts[1])) }.getOrNull()
                    parts.size == 2 && parts[0] == "genre" ->
                        runCatching { AutoNode.Genre(dec(parts[1])) }.getOrNull()
                    parts.size == 4 && parts[0] == "play" && parts[1] == "album" -> {
                        val idx = parts[3].toIntOrNull()?.takeIf { it >= 0 } ?: return null
                        runCatching { AutoNode.PlayAlbumTrack(dec(parts[2]), idx) }.getOrNull()
                    }
                    parts.size == 3 && parts[0] == "play" && parts[1] == "search_track" ->
                        runCatching { AutoNode.PlaySearchTrack(dec(parts[2])) }.getOrNull()
                    parts.size == 3 && parts[0] == "play" && parts[1] == "mix" ->
                        runCatching { AutoNode.PlayMix(kind = dec(parts[2])) }.getOrNull()
                    parts.size == 4 && parts[0] == "play" && parts[1] == "mix" ->
                        runCatching {
                            val arg = dec(parts[3])
                            when (parts[2]) {
                                "artist" -> AutoNode.PlayMix(kind = "artist", arg = arg)
                                "genre_albums" -> AutoNode.PlayMix(kind = "genre", arg = arg, mode = "albums")
                                "genre_tracks" -> AutoNode.PlayMix(kind = "genre", arg = arg, mode = "tracks")
                                else -> null
                            }
                        }.getOrNull()
                    else -> null
                }
            }
        }
    }

    fun <T> paginate(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (items.isEmpty() || page < 0 || pageSize <= 0) return emptyList()
        if (pageSize == Int.MAX_VALUE) {
            return if (page == 0) items else emptyList()
        }
        val fromLong = page.toLong() * pageSize.toLong()
        if (fromLong >= items.size.toLong()) return emptyList()
        val from = fromLong.toInt()
        val to = minOf(items.size.toLong(), fromLong + pageSize.toLong()).toInt()
        return items.subList(from, to)
    }
}
