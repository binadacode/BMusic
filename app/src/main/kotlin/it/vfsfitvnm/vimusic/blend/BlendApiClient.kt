package it.vfsfitvnm.vimusic.blend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class BlendTrackDto(
    val uri: String?,
    val title: String,
    val artists: String,
    val durationMs: Long?
)

data class BlendSubmissionDto(
    val id: String,
    val contributorName: String,
    val source: String, // "spotify" | "youtube"
    val playlistId: String,
    val playlistUrl: String,
    val title: String,
    val thumbnailUrl: String?,
    val trackCount: Int,
    val truncated: Boolean,
    val tracks: List<BlendTrackDto>
)

data class BlendRoomDto(
    val code: String,
    val name: String,
    val hostName: String,
    val locked: Boolean,
    val shareUrl: String,
    val hostSecret: String? = null,
    val submissions: List<BlendSubmissionDto> = emptyList()
)

data class BlendUpNextTrackDto(
    val trackId: String,
    val title: String,
    val artists: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val pickers: List<String> = emptyList()
)

data class BlendNowPlayingPayload(
    val trackId: String,
    val title: String,
    val artists: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
    val positionMs: Long,
    val isPlaying: Boolean,
    val source: String = "youtube",
    val pickerName: String? = null,
    val pickers: List<String> = emptyList(),
    val upNext: List<BlendUpNextTrackDto> = emptyList()
)

data class BlendAvatarDto(
    val headShape: String = "round",
    val skin: String = "peach",
    val ears: String = "none",
    val hairStyle: String = "wavy",
    val hairColor: String = "ink",
    val eyes: String = "classic",
    val mouth: String = "smile",
    val topStyle: String = "hoodie",
    val topColor: String = "terracotta",
    val sleeve: String = "long",
    val armPose: String = "relaxed",
    val pantsStyle: String = "joggers",
    val pantsColor: String = "charcoal",
    val shoeStyle: String = "sneakers",
    val shoeColor: String = "white",
    val danceStyle: String = "groove",
    val vibe: String = "gentle",
    val pedestal: String = "oat",
    val prop: String = "none"
)

data class BlendMemberDto(
    val clientId: String,
    val displayName: String,
    val avatar: BlendAvatarDto,
    val hasCustomAvatar: Boolean,
    val isHost: Boolean,
    val isOnline: Boolean,
    val currentVote: String?
)

data class BlendLiveStatusDto(
    val shouldSkipTrackId: String?,
    val cheerCount: Int,
    val skipCount: Int,
    val skipThreshold: Int,
    val onlineCount: Int,
    val submissionCount: Int,
    val roomName: String = "Blend",
    val hostName: String = "Host",
    val members: List<BlendMemberDto> = emptyList()
)

object BlendApiClient {
    const val DEFAULT_SERVER_URL = "https://vimusic-blend.vercel.app"
    private const val TIMEOUT_MS = 20_000

    fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    /**
     * Parses either a full blend URL (e.g. `https://my-blend.vercel.app/b/abc12345`)
     * or a bare room code (`abc12345`) using [defaultServerUrl].
     */
    fun parseBlendInput(input: String, defaultServerUrl: String): Pair<String, String>? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val urlRegex = Regex("""^(https?://[^/]+)/b/([A-Za-z0-9_-]{4,32})/?(?:\?.*)?$""", RegexOption.IGNORE_CASE)
        urlRegex.matchEntire(trimmed)?.let { match ->
            return match.groupValues[1].trimEnd('/') to match.groupValues[2].lowercase()
        }

        val codeRegex = Regex("""^[A-Za-z0-9_-]{4,32}$""")
        if (codeRegex.matches(trimmed)) {
            val server = normalizeServerUrl(defaultServerUrl)
            if (server.isNotEmpty()) {
                return server to trimmed.lowercase()
            }
        }
        return null
    }

    suspend fun createRoom(
        serverUrl: String,
        name: String,
        hostName: String,
        hostAvatar: BlendAvatarDto? = null
    ): Result<BlendRoomDto> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeServerUrl(serverUrl)
            require(base.isNotEmpty()) { "Set your Blend server URL in Settings -> Other first." }

            val payload = JSONObject().apply {
                put("name", name.trim())
                put("hostName", hostName.trim().ifEmpty { "Host" })
                if (hostAvatar != null) {
                    put("hostAvatar", BlendHostAvatarStore.toJsonObject(hostAvatar))
                }
            }
            val json = requestJson(
                method = "POST",
                url = "$base/api/blends",
                body = payload
            )
            parseRoom(json, base)
        }
    }

    suspend fun fetchRoom(
        serverUrl: String,
        code: String,
        refresh: Boolean = true
    ): Result<BlendRoomDto> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeServerUrl(serverUrl)
            require(base.isNotEmpty()) { "Blend server URL is missing." }

            val encodedCode = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
            val suffix = if (refresh) "?refresh=1" else ""
            val json = requestJson(
                method = "GET",
                url = "$base/api/blends/$encodedCode$suffix"
            )
            parseRoom(json, base)
        }
    }

    suspend fun updateRoom(
        serverUrl: String,
        code: String,
        hostSecret: String,
        name: String? = null,
        locked: Boolean? = null
    ): Result<BlendRoomDto> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeServerUrl(serverUrl)
            val encodedCode = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
            val payload = JSONObject().apply {
                if (name != null) put("name", name)
                if (locked != null) put("locked", locked)
            }
            val json = requestJson(
                method = "PATCH",
                url = "$base/api/blends/$encodedCode",
                body = payload,
                headers = mapOf("X-Host-Secret" to hostSecret)
            )
            parseRoom(json, base)
        }
    }

    suspend fun deleteSubmission(
        serverUrl: String,
        code: String,
        submissionId: String,
        hostSecret: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeServerUrl(serverUrl)
            val encodedCode = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
            val encodedId = URLEncoder.encode(submissionId, "UTF-8")
            requestJson(
                method = "DELETE",
                url = "$base/api/blends/$encodedCode/submissions/$encodedId",
                headers = mapOf("X-Host-Secret" to hostSecret)
            )
            Unit
        }
    }

    suspend fun pushHostAvatar(
        serverUrl: String,
        code: String,
        hostSecret: String,
        hostName: String,
        avatar: BlendAvatarDto?
    ): Result<BlendLiveStatusDto> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeServerUrl(serverUrl)
            require(base.isNotEmpty()) { "Blend server URL is missing." }
            val encodedCode = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
            pushHostAvatarInternal(
                base = base,
                encodedCode = encodedCode,
                hostSecret = hostSecret,
                hostName = hostName,
                avatar = avatar
            )
        }
    }

    private fun pushHostAvatarInternal(
        base: String,
        encodedCode: String,
        hostSecret: String,
        hostName: String,
        avatar: BlendAvatarDto?
    ): BlendLiveStatusDto {
        val payload = JSONObject().apply {
            put("action", "avatar")
            put("clientId", "host")
            put("displayName", hostName.trim().ifEmpty { "Host" })
            put("avatar", if (avatar != null) BlendHostAvatarStore.toJsonObject(avatar) else JSONObject())
        }
        val json = requestJson(
            method = "POST",
            url = "$base/api/blends/$encodedCode/live",
            body = payload,
            headers = mapOf("X-Host-Secret" to hostSecret)
        )
        return parseLiveStatus(json)
    }

    suspend fun pushLivePlayback(
        serverUrl: String,
        code: String,
        hostSecret: String,
        nowPlaying: BlendNowPlayingPayload?,
        hostName: String? = null,
        hostAvatar: BlendAvatarDto? = null,
        syncHostAvatar: Boolean = false
    ): Result<BlendLiveStatusDto> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeServerUrl(serverUrl)
            require(base.isNotEmpty()) { "Blend server URL is missing." }

            val encodedCode = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
            val payload = JSONObject().apply {
                put("action", "playback")
                val cleanHostName = hostName?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanHostName != null) {
                    put("hostName", cleanHostName)
                }
                if (syncHostAvatar) {
                    put(
                        "hostAvatar",
                        if (hostAvatar != null) BlendHostAvatarStore.toJsonObject(hostAvatar) else JSONObject()
                    )
                }
                if (nowPlaying == null) {
                    put("nowPlaying", JSONObject.NULL)
                } else {
                    val npJson = JSONObject().apply {
                        put("trackId", nowPlaying.trackId)
                        put("title", nowPlaying.title)
                        put("artists", nowPlaying.artists)
                        if (nowPlaying.thumbnailUrl != null) {
                            put("thumbnailUrl", nowPlaying.thumbnailUrl)
                        }
                        put("durationMs", nowPlaying.durationMs.coerceAtLeast(0L))
                        put("positionMs", nowPlaying.positionMs.coerceAtLeast(0L))
                        put("isPlaying", nowPlaying.isPlaying)
                        put("source", nowPlaying.source)
                        val resolvedPickerName = nowPlaying.pickerName?.trim()?.takeIf { it.isNotEmpty() }
                            ?: nowPlaying.pickers.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
                        if (resolvedPickerName != null) {
                            put("pickerName", resolvedPickerName)
                        }
                        if (nowPlaying.pickers.isNotEmpty()) {
                            val pickersArr = JSONArray()
                            for (p in nowPlaying.pickers.take(8)) pickersArr.put(p)
                            put("pickers", pickersArr)
                        }
                        val upNextArr = JSONArray()
                        for (item in nowPlaying.upNext.take(8)) {
                            upNextArr.put(
                                JSONObject().apply {
                                    put("trackId", item.trackId)
                                    put("title", item.title)
                                    put("artists", item.artists)
                                    if (item.thumbnailUrl != null) {
                                        put("thumbnailUrl", item.thumbnailUrl)
                                    }
                                    put("durationMs", item.durationMs.coerceAtLeast(0L))
                                    if (item.pickers.isNotEmpty()) {
                                        val itemPickersArr = JSONArray()
                                        for (p in item.pickers.take(8)) itemPickersArr.put(p)
                                        put("pickers", itemPickersArr)
                                    }
                                }
                            )
                        }
                        put("upNext", upNextArr)
                    }
                    put("nowPlaying", npJson)
                }
            }

            val json = requestJson(
                method = "POST",
                url = "$base/api/blends/$encodedCode/live",
                body = payload,
                headers = mapOf("X-Host-Secret" to hostSecret)
            )

            var status = parseLiveStatus(json)
            if (syncHostAvatar && nowPlaying != null) {
                val hostMember = status.members.firstOrNull { it.isHost }
                val needsAvatarFallback =
                    (hostAvatar != null && (hostMember == null || !hostMember.hasCustomAvatar || hostMember.avatar != hostAvatar)) ||
                        (hostAvatar == null && hostMember?.hasCustomAvatar == true)
                if (needsAvatarFallback) {
                    status = runCatching {
                        pushHostAvatarInternal(
                            base = base,
                            encodedCode = encodedCode,
                            hostSecret = hostSecret,
                            hostName = hostName?.takeIf { it.isNotBlank() } ?: status.hostName,
                            avatar = hostAvatar
                        )
                    }.getOrDefault(status)
                }
            }
            status
        }
    }

    private fun parseLiveStatus(json: JSONObject): BlendLiveStatusDto {
        val skipCmd = json.optJSONObject("skipCommand")
        val votesObj = json.optJSONObject("votes")
        val roomObj = json.optJSONObject("room")
        val membersArr = json.optJSONArray("members") ?: JSONArray()
        val members = buildList(membersArr.length()) {
            for (i in 0 until membersArr.length()) {
                val m = membersArr.optJSONObject(i) ?: continue
                val clientId = m.optString("clientId").trim()
                if (clientId.isEmpty()) continue
                val avatarObj = m.optJSONObject("avatar")
                val hasCustomAvatar = avatarObj != null && avatarObj.length() > 0
                val voteRaw = m.optString("currentVote").takeIf { it == "cheer" || it == "skip" }
                add(
                    BlendMemberDto(
                        clientId = clientId,
                        displayName = m.optString("displayName", "Guest").trim().ifEmpty { "Guest" },
                        avatar = parseAvatar(avatarObj),
                        hasCustomAvatar = hasCustomAvatar,
                        isHost = m.optBoolean("isHost", false),
                        isOnline = m.optBoolean("isOnline", true),
                        currentVote = voteRaw
                    )
                )
            }
        }
        return BlendLiveStatusDto(
            shouldSkipTrackId = skipCmd?.optString("trackId")?.takeIf { it.isNotBlank() && it != "null" },
            cheerCount = votesObj?.optInt("cheerCount", 0) ?: 0,
            skipCount = votesObj?.optInt("skipCount", 0) ?: 0,
            skipThreshold = votesObj?.optInt("skipThreshold", 1) ?: 1,
            onlineCount = json.optInt("onlineCount", 1),
            submissionCount = roomObj?.optInt("submissionCount", 0) ?: 0,
            roomName = roomObj?.optString("name", "Blend")?.takeIf { it.isNotBlank() } ?: "Blend",
            hostName = roomObj?.optString("hostName", "Host")?.takeIf { it.isNotBlank() } ?: "Host",
            members = members
        )
    }

    private fun requestJson(
        method: String,
        url: String,
        body: JSONObject? = null,
        headers: Map<String, String> = emptyMap()
    ): JSONObject {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }

        try {
            if (body != null) {
                conn.outputStream.use { out ->
                    out.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }

            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
            }.orEmpty()

            val json = runCatching { JSONObject(text) }.getOrNull()
            if (status !in 200..299) {
                val message = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: "Server returned HTTP $status"
                throw IllegalStateException(message)
            }
            return json ?: JSONObject()
        } finally {
            conn.disconnect()
        }
    }

    private fun parseAvatar(obj: JSONObject?): BlendAvatarDto {
        if (obj == null) return BlendAvatarDto()
        fun str(key: String, default: String): String =
            obj.optString(key, default).takeIf { it.isNotBlank() && it != "null" } ?: default

        return BlendAvatarDto(
            headShape = str("headShape", "round"),
            skin = str("skin", "peach"),
            ears = str("ears", "none"),
            hairStyle = str("hairStyle", "wavy"),
            hairColor = str("hairColor", "ink"),
            eyes = str("eyes", "classic"),
            mouth = str("mouth", "smile"),
            topStyle = str("topStyle", "hoodie"),
            topColor = str("topColor", "terracotta"),
            sleeve = str("sleeve", "long"),
            armPose = str("armPose", "relaxed"),
            pantsStyle = str("pantsStyle", "joggers"),
            pantsColor = str("pantsColor", "charcoal"),
            shoeStyle = str("shoeStyle", "sneakers"),
            shoeColor = str("shoeColor", "white"),
            danceStyle = str("danceStyle", "groove"),
            vibe = str("vibe", "gentle"),
            pedestal = str("pedestal", "oat"),
            prop = str("prop", "none")
        )
    }

    private fun parseRoom(json: JSONObject, baseUrl: String): BlendRoomDto {
        val code = json.getString("code")
        val subsArray = json.optJSONArray("submissions") ?: JSONArray()
        val submissions = buildList(subsArray.length()) {
            for (i in 0 until subsArray.length()) {
                val obj = subsArray.optJSONObject(i) ?: continue
                val tracksArr = obj.optJSONArray("tracks") ?: JSONArray()
                val tracks = buildList(tracksArr.length()) {
                    for (j in 0 until tracksArr.length()) {
                        val t = tracksArr.optJSONObject(j) ?: continue
                        val title = t.optString("title").trim()
                        if (title.isNotEmpty()) {
                            add(
                                BlendTrackDto(
                                    uri = t.optString("uri").takeIf { it.isNotBlank() && it != "null" },
                                    title = title,
                                    artists = t.optString("artists").trim(),
                                    durationMs = if (t.has("durationMs") && !t.isNull("durationMs")) {
                                        t.optLong("durationMs")
                                    } else {
                                        null
                                    }
                                )
                            )
                        }
                    }
                }
                add(
                    BlendSubmissionDto(
                        id = obj.optString("id"),
                        contributorName = obj.optString("contributorName", "Friend"),
                        source = obj.optString("source"),
                        playlistId = obj.optString("playlistId"),
                        playlistUrl = obj.optString("playlistUrl"),
                        title = obj.optString("title", "Playlist"),
                        thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() && it != "null" },
                        trackCount = obj.optInt("trackCount", tracks.size),
                        truncated = obj.optBoolean("truncated", false),
                        tracks = tracks
                    )
                )
            }
        }

        return BlendRoomDto(
            code = code,
            name = json.optString("name", "Blend"),
            hostName = json.optString("hostName", "Host"),
            locked = json.optBoolean("locked", false),
            shareUrl = json.optString("shareUrl").takeIf { it.isNotBlank() } ?: "$baseUrl/b/$code",
            hostSecret = json.optString("hostSecret").takeIf { it.isNotBlank() && it != "null" },
            submissions = submissions
        )
    }
}
