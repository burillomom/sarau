package app.sarau.data

import app.sarau.model.Album
import app.sarau.model.AlbumDetail
import app.sarau.model.AlbumLinerNotes
import app.sarau.model.AlexaAuthStartResponse
import app.sarau.model.AlexaRemoteStatusResponse
import app.sarau.model.Artist
import app.sarau.model.ArtistDetail
import app.sarau.model.ArtistDiscographyCheck
import app.sarau.model.DownloadJob
import app.sarau.model.DownloadsState
import app.sarau.model.EditGenresRequest
import app.sarau.model.ExternalAlbum
import app.sarau.model.Genre
import app.sarau.model.GenreHierarchyResponse
import app.sarau.model.GenreMutationResponse
import app.sarau.model.GenreWriteResult
import app.sarau.model.HealthResponse
import app.sarau.model.HomeShelf
import app.sarau.model.ListenBrainzStatus
import app.sarau.model.ListeningStats
import app.sarau.model.Lyrics
import app.sarau.model.LyricsIndexStatus
import app.sarau.model.LyricsSearchResponse
import app.sarau.model.MixPlaylist
import app.sarau.model.PartyStatus
import app.sarau.model.Playlist
import app.sarau.model.PlaylistDetail
import app.sarau.model.PortableAlbumDevicesResponse
import app.sarau.model.QrMatrix
import app.sarau.model.RemoveGenreRequest
import app.sarau.model.RenameGenreRequest
import app.sarau.model.RequestDownloadBody
import app.sarau.model.SearchResults
import app.sarau.model.SetGenreParentRequest
import app.sarau.model.StarredItems
import app.sarau.model.StatMonthsResponse
import app.sarau.model.WeatherConfigResponse
import app.sarau.model.WeatherCurrentResponse
import app.sarau.model.WeatherLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class SarauApi(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    @Volatile
    var localCoverResolver: ((String) -> String?)? = null

    private val tagHttp: OkHttpClient by lazy {
        http.newBuilder()
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun Request.Builder.withAuth(config: SarauConfig): Request.Builder {
        if (config.authToken.isNotEmpty()) {
            header("Authorization", "Bearer ${config.authToken}")
        }
        return this
    }

    private suspend inline fun <reified T> getJson(config: SarauConfig, path: String): T =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${config.hubUrl}$path")
                .withAuth(config)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Hub retornou ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                json.decodeFromString<T>(body)
            }
        }

    suspend fun checkHealth(hubUrl: String): HealthResponse = withContext(Dispatchers.IO) {
        val clean = hubUrl.trim().trimEnd('/')
        val req = Request.Builder().url("$clean/api/health").get().build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Hub retornou ${resp.code}")
            }
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun getHome(config: SarauConfig): HomeShelf = getJson(config, "/api/library/home")

    suspend fun getPortableAlbumDevices(config: SarauConfig): PortableAlbumDevicesResponse =
        getJson(config, "/api/portable/album-devices")

    suspend fun getMix(
        config: SarauConfig,
        kind: String = "random",
        mode: String? = null,
        id: String? = null,
        genre: String? = null,
        fromYear: Int? = null,
        toYear: Int? = null,
        hour: Int? = null,
        weekday: Int? = null,
        condition: String? = null,
        tempC: Double? = null,
        size: Int = 40,
    ): MixPlaylist {
        val params = buildList {
            add("kind=${enc(kind)}")
            add("size=$size")
            if (!mode.isNullOrBlank()) add("mode=${enc(mode)}")
            if (!id.isNullOrBlank()) add("id=${enc(id)}")
            if (!genre.isNullOrBlank()) add("genre=${enc(genre)}")
            if (fromYear != null) add("from_year=$fromYear")
            if (toYear != null) add("to_year=$toYear")
            if (hour != null) add("hour=$hour")
            if (weekday != null) add("weekday=$weekday")
            if (!condition.isNullOrBlank()) add("condition=${enc(condition)}")
            if (tempC != null) add("temp_c=$tempC")
        }.joinToString("&")
        return getJson(config, "/api/library/mix?$params")
    }

    suspend fun getCurrentWeather(config: SarauConfig): WeatherCurrentResponse =
        getJson(config, "/api/weather/current")

    suspend fun getStats(
        config: SarauConfig,
        range: String = "30d",
        month: String? = null,
    ): ListeningStats {
        val tzOffsetMin = -java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        val monthParam = if (!month.isNullOrBlank()) "&month=${enc(month)}" else ""
        return getJson(config, "/api/stats?range=${enc(range)}&tz_offset_min=$tzOffsetMin$monthParam")
    }

    suspend fun getStatsMonths(config: SarauConfig): List<String> {
        val tzOffsetMin = -java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
        return getJson<StatMonthsResponse>(config, "/api/stats/months?tz_offset_min=$tzOffsetMin").months
    }

    suspend fun getPartyStatus(config: SarauConfig): PartyStatus =
        getJson(config, "/api/party/status")

    suspend fun startParty(config: SarauConfig): PartyStatus = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/party/start")
            .withAuth(config)
            .post("".toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun stopParty(config: SarauConfig): PartyStatus = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/party/stop")
            .withAuth(config)
            .post("".toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun getPartyQrMatrix(config: SarauConfig, url: String): QrMatrix =
        getJson(config, "/api/party/qr?url=${enc(url)}")

    suspend fun getListenBrainzStatus(config: SarauConfig): ListenBrainzStatus =
        getJson(config, "/api/listenbrainz/config")

    suspend fun saveListenBrainzConfig(
        config: SarauConfig,
        apiUrl: String,
        token: String,
    ): ListenBrainzStatus = withContext(Dispatchers.IO) {
        val cleanUrl = apiUrl.trim().replace("\"", "")
        val cleanTok = token.trim().replace("\"", "")
        val body = """{"api_url":"$cleanUrl","token":"$cleanTok","enabled":true}"""
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("${config.hubUrl}/api/listenbrainz/config")
            .withAuth(config)
            .put(body)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Falha ao validar token (${resp.code})")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun clearListenBrainzConfig(config: SarauConfig): ListenBrainzStatus =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("${config.hubUrl}/api/listenbrainz/config")
                .withAuth(config)
                .delete()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
                json.decodeFromString(resp.body?.string().orEmpty())
            }
        }

    suspend fun searchWeatherCities(
        config: SarauConfig,
        query: String,
        lang: String = "en",
    ): List<WeatherLocation> =
        getJson(config, "/api/weather/search?q=${enc(query)}&lang=${enc(lang)}")

    suspend fun saveWeatherConfig(
        config: SarauConfig,
        location: WeatherLocation,
    ): WeatherConfigResponse = withContext(Dispatchers.IO) {
        val body = json.encodeToString(location)
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("${config.hubUrl}/api/weather/config")
            .withAuth(config)
            .put(body)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Hub retornou ${resp.code}")
            }
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun clearWeatherConfig(config: SarauConfig) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/weather/config")
            .withAuth(config)
            .delete()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Hub retornou ${resp.code}")
            }
        }
    }

    suspend fun getAlbums(
        config: SarauConfig,
        kind: String = "by_year_desc",
        size: Int = 180,
        genre: String? = null,
    ): List<Album> {
        val genreParam = if (!genre.isNullOrBlank()) "&genre=${enc(genre)}" else ""
        return getJson(config, "/api/library/albums?kind=${enc(kind)}&size=$size$genreParam")
    }

    suspend fun getGenres(config: SarauConfig): List<Genre> =
        getJson(config, "/api/library/genres")

    suspend fun getGenreTree(config: SarauConfig): GenreHierarchyResponse =
        getJson(config, "/api/library/genres/tree")

    private suspend inline fun <reified B, reified R> sendTagJson(
        config: SarauConfig,
        method: String,
        path: String,
        body: B?,
    ): R = withContext(Dispatchers.IO) {
        val mediaType = "application/json".toMediaType()
        val reqBody = if (body != null) json.encodeToString(body).toRequestBody(mediaType) else "".toRequestBody(mediaType)
        val req = Request.Builder()
            .url("${config.hubUrl}$path")
            .withAuth(config)
            .method(method, reqBody)
            .build()
        tagHttp.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    val obj = json.decodeFromString<kotlinx.serialization.json.JsonObject>(raw)
                    obj["error"]?.toString()?.trim('"')
                }.getOrNull()
                throw IllegalStateException(msg?.takeIf { it.isNotBlank() } ?: "Hub retornou ${resp.code}")
            }
            json.decodeFromString<R>(raw)
        }
    }

    suspend fun updateAlbumGenres(
        config: SarauConfig,
        albumId: String,
        req: EditGenresRequest,
    ): GenreWriteResult = sendTagJson(config, "PUT", "/api/library/albums/${enc(albumId)}/genres", req)

    suspend fun updateTrackGenres(
        config: SarauConfig,
        trackId: String,
        req: EditGenresRequest,
    ): GenreWriteResult = sendTagJson(config, "PUT", "/api/library/tracks/${enc(trackId)}/genres", req)

    suspend fun updateArtistGenres(
        config: SarauConfig,
        artistId: String,
        req: EditGenresRequest,
    ): GenreWriteResult = sendTagJson(config, "PUT", "/api/library/artists/${enc(artistId)}/genres", req)

    suspend fun setGenreParent(
        config: SarauConfig,
        req: SetGenreParentRequest,
    ): GenreMutationResponse = sendTagJson(config, "PUT", "/api/library/genres/hierarchy", req)

    suspend fun renameGenre(
        config: SarauConfig,
        req: RenameGenreRequest,
    ): GenreMutationResponse = sendTagJson(config, "POST", "/api/library/genres/rename", req)

    suspend fun removeGenre(
        config: SarauConfig,
        req: RemoveGenreRequest,
    ): GenreMutationResponse = sendTagJson(config, "POST", "/api/library/genres/remove", req)

    suspend fun syncGenreHierarchy(
        config: SarauConfig,
    ): GenreMutationResponse = sendTagJson<Unit?, GenreMutationResponse>(config, "POST", "/api/library/genres/sync", null)

    suspend fun getAlbumDetail(config: SarauConfig, id: String): AlbumDetail =
        getJson(config, "/api/library/albums/${enc(id)}")

    suspend fun getAlbumNotes(
        config: SarauConfig,
        id: String,
        lang: String = "pt",
    ): AlbumLinerNotes =
        getJson(config, "/api/library/albums/${enc(id)}/notes?lang=${enc(lang)}")

    suspend fun getArtists(config: SarauConfig): List<Artist> =
        getJson(config, "/api/library/artists")

    suspend fun getArtistDetail(config: SarauConfig, id: String): ArtistDetail =
        getJson(config, "/api/library/artists/${enc(id)}")

    suspend fun getArtistDiscography(
        config: SarauConfig,
        id: String,
        lang: String = "pt",
    ): ArtistDiscographyCheck =
        getJson(config, "/api/library/artists/${enc(id)}/discography?lang=${enc(lang)}")

    suspend fun getPlaylists(config: SarauConfig): List<Playlist> =
        getJson(config, "/api/library/playlists")

    suspend fun getPlaylistDetail(config: SarauConfig, id: String): PlaylistDetail =
        getJson(config, "/api/library/playlists/${enc(id)}")

    suspend fun getStarred(config: SarauConfig): StarredItems =
        getJson(config, "/api/library/starred")

    suspend fun search(config: SarauConfig, query: String): SearchResults =
        getJson(config, "/api/library/search?q=${enc(query)}")

    suspend fun discoverExternalAlbums(config: SarauConfig, query: String): List<ExternalAlbum> =
        getJson(config, "/api/library/discover?q=${enc(query)}")

    suspend fun getDownloads(config: SarauConfig): DownloadsState =
        getJson(config, "/api/downloads")

    suspend fun requestAlbumDownload(
        config: SarauConfig,
        body: RequestDownloadBody,
    ): DownloadJob = withContext(Dispatchers.IO) {
        val payload = json.encodeToString(body).toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("${config.hubUrl}/api/downloads")
            .withAuth(config)
            .post(payload)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun nextDownloadSource(config: SarauConfig, id: String): DownloadJob = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/downloads/${enc(id)}/next-source")
            .withAuth(config)
            .post("".toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun cancelDownload(config: SarauConfig, id: String): DownloadJob = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/downloads/${enc(id)}/cancel")
            .withAuth(config)
            .post("".toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun retryDownload(config: SarauConfig, id: String): DownloadJob = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/downloads/${enc(id)}/retry")
            .withAuth(config)
            .post("".toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun clearFinishedDownloads(config: SarauConfig) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/downloads/finished")
            .withAuth(config)
            .delete()
            .build()
        http.newCall(req).execute().close()
    }

    suspend fun searchLyrics(
        config: SarauConfig,
        query: String,
        limit: Int = 15,
    ): LyricsSearchResponse =
        getJson(config, "/api/library/lyrics/search?q=${enc(query)}&limit=$limit")

    suspend fun getLyricsIndexStatus(config: SarauConfig): LyricsIndexStatus =
        getJson(config, "/api/library/lyrics/index/status")

    suspend fun startLyricsIndex(config: SarauConfig): LyricsIndexStatus = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${config.hubUrl}/api/library/lyrics/index")
            .withAuth(config)
            .post("".toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Hub retornou ${resp.code}")
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun getLyrics(config: SarauConfig, trackId: String, artist: String, title: String): Lyrics =
        getJson(config, "/api/library/lyrics/${enc(trackId)}?artist=${enc(artist)}&title=${enc(title)}")

    suspend fun getAlexaRemoteStatus(config: SarauConfig): AlexaRemoteStatusResponse =
        getJson(config, "/api/alexa/remote/status")

    suspend fun startAlexaAuth(
        config: SarauConfig,
        domain: String = "amazon.com.br",
        locale: String = "pt-BR",
        invocation: String = "sarau",
    ): AlexaAuthStartResponse = withContext(Dispatchers.IO) {
        val payload = """{"domain":"$domain","locale":"$locale","invocation":"$invocation"}"""
            .toRequestBody("application/json".toMediaType())
        val req = Request.Builder()
            .url("${config.hubUrl}/api/alexa/auth/start")
            .withAuth(config)
            .post(payload)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Hub retornou ${resp.code}")
            }
            json.decodeFromString(resp.body?.string().orEmpty())
        }
    }

    suspend fun setStarred(config: SarauConfig, id: String, starred: Boolean) = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url("${config.hubUrl}/api/library/star/${enc(id)}")
            .withAuth(config)
        val req = if (starred) {
            builder.post("".toRequestBody(null)).build()
        } else {
            builder.delete().build()
        }
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Erro ao favoritar (${resp.code})")
        }
    }

    suspend fun scrobble(config: SarauConfig, trackId: String, submission: Boolean) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = """{"submission":$submission}"""
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("${config.hubUrl}/api/library/scrobble/${enc(trackId)}")
                .withAuth(config)
                .post(payload)
                .build()
            http.newCall(req).execute().close()
        }
    }

    fun coverUrl(config: SarauConfig, coverId: String?, size: Int = 400): String? {
        if (coverId.isNullOrBlank()) return null
        localCoverResolver?.invoke(coverId)?.let { return it }
        val token = if (config.authToken.isNotEmpty()) "&token=${enc(config.authToken)}" else ""
        return "${config.hubUrl}/api/media/cover/${enc(coverId)}?size=$size$token"
    }

    fun fetchCoverBytes(config: SarauConfig, coverId: String, size: Int = 400): ByteArray? {
        if (coverId.isBlank()) return null
        return runCatching {
            val req = Request.Builder()
                .url("${config.hubUrl}/api/media/cover/${enc(coverId)}?size=$size")
                .withAuth(config)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.bytes() else null
            }
        }.getOrNull()
    }

    fun streamUrl(config: SarauConfig, trackId: String): String {
        val token = if (config.authToken.isNotEmpty()) "?token=${enc(config.authToken)}" else ""
        return "${config.hubUrl}/api/media/stream/${enc(trackId)}$token"
    }

    fun wsUrl(config: SarauConfig): String {
        val base = when {
            config.hubUrl.startsWith("https://") -> "wss://" + config.hubUrl.removePrefix("https://")
            config.hubUrl.startsWith("http://") -> "ws://" + config.hubUrl.removePrefix("http://")
            else -> "ws://${config.hubUrl}"
        }
        val token = if (config.authToken.isNotEmpty()) "?token=${enc(config.authToken)}" else ""
        return "$base/api/ws$token"
    }
}
