package it.vfsfitvnm.vimusic.blend

import it.vfsfitvnm.vimusic.Database
import it.vfsfitvnm.vimusic.internal
import it.vfsfitvnm.vimusic.path
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight persisted store mapping Blend playlistId -> (songId -> ordered list of picker names).
 * Avoids requiring a Room DB schema migration while keeping live playback attribution instant on
 * the main thread and surviving app restarts.
 */
object BlendPickerStore {
    private val memoryCache = ConcurrentHashMap<Long, Map<String, List<String>>>()

    private fun storeFile(playlistId: Long): File? = runCatching {
        val dbPath = Database.internal.path ?: return null
        val dir = File(dbPath).parentFile ?: return null
        File(dir, "blend_pickers_$playlistId.json")
    }.getOrNull()

    fun save(playlistId: Long, songPickers: Map<String, List<String>>) {
        val cleaned = LinkedHashMap<String, List<String>>(songPickers.size)
        for ((songId, pickers) in songPickers) {
            val cleanList = pickers
                .map { it.trim().take(40) }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(8)
            if (cleanList.isNotEmpty()) {
                cleaned[songId] = cleanList
            }
        }
        memoryCache[playlistId] = cleaned

        runCatching {
            val file = storeFile(playlistId) ?: return
            val json = JSONObject()
            for ((songId, pickers) in cleaned) {
                val arr = JSONArray()
                for (name in pickers) arr.put(name)
                json.put(songId, arr)
            }
            file.writeText(json.toString(), Charsets.UTF_8)
        }
    }

    fun load(playlistId: Long): Map<String, List<String>> {
        memoryCache[playlistId]?.let { return it }

        val loaded = runCatching {
            val file = storeFile(playlistId)
            if (file == null || !file.exists()) {
                emptyMap()
            } else {
                val json = JSONObject(file.readText(Charsets.UTF_8))
                val map = LinkedHashMap<String, List<String>>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val songId = keys.next()
                    val arr = json.optJSONArray(songId) ?: continue
                    val list = buildList(arr.length()) {
                        for (i in 0 until arr.length()) {
                            val name = arr.optString(i).trim()
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                    if (list.isNotEmpty()) map[songId] = list
                }
                map
            }
        }.getOrDefault(emptyMap())

        if (loaded.isNotEmpty()) {
            memoryCache[playlistId] = loaded
        }
        return loaded
    }

    fun pickersFor(playlistId: Long, songId: String): List<String> =
        memoryCache[playlistId]?.get(songId).orEmpty()
}
