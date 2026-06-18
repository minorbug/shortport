package com.shortport.radio

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Persisted tuning so a cold start resumes where the user left off. */
data class SavedSettings(
    val host: String, val name: String, val location: String,
    val freqKhz: Double, val mode: Mode, val bandwidthHz: Int, val wfZoom: Int, val volume: Float,
    val memories: List<MemorySlot?> = emptyList(),
)

interface SettingsStore {
    fun load(): SavedSettings?
    fun save(s: SavedSettings)
}

/** SharedPreferences-backed store. */
class PrefsSettingsStore(context: Context) : SettingsStore {
    private val p = context.applicationContext.getSharedPreferences("shortport", Context.MODE_PRIVATE)

    override fun load(): SavedSettings? {
        val host = p.getString("host", null) ?: return null   // nothing saved yet → cold default
        return SavedSettings(
            host = host,
            name = p.getString("name", host) ?: host,
            location = p.getString("location", "") ?: "",
            freqKhz = p.getString("freq", "9750.0")?.toDoubleOrNull() ?: 9750.0,
            mode = runCatching { Mode.valueOf(p.getString("mode", "AM")!!) }.getOrDefault(Mode.AM),
            bandwidthHz = p.getInt("bw", 6000),
            wfZoom = p.getInt("zoom", 9),
            volume = p.getFloat("vol", 0.7f),
            memories = loadMemories(p.getString("memories", null)),
        )
    }

    override fun save(s: SavedSettings) {
        p.edit()
            .putString("host", s.host).putString("name", s.name).putString("location", s.location)
            .putString("freq", s.freqKhz.toString())
            .putString("mode", s.mode.name).putInt("bw", s.bandwidthHz).putInt("zoom", s.wfZoom)
            .putFloat("vol", s.volume)
            .putString("memories", saveMemories(s.memories))
            .apply()
    }
}

private fun saveMemories(memories: List<MemorySlot?>): String {
    val arr = JSONArray()
    memories.forEach { m ->
        if (m == null) arr.put(JSONObject.NULL)
        else arr.put(JSONObject().apply {
            put("host", m.host); put("name", m.name); put("location", m.location)
            put("freq", m.freqKhz); put("mode", m.mode.name); put("bw", m.bandwidthHz)
        })
    }
    return arr.toString()
}

private fun loadMemories(json: String?): List<MemorySlot?> {
    json ?: return emptyList()
    return runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map { i ->
            if (arr.isNull(i)) null else arr.getJSONObject(i).let { o ->
                MemorySlot(
                    o.getString("host"), o.getString("name"), o.optString("location"),
                    o.getDouble("freq"),
                    runCatching { Mode.valueOf(o.getString("mode")) }.getOrDefault(Mode.AM),
                    o.getInt("bw"),
                )
            }
        }
    }.getOrDefault(emptyList())
}
