package org.fot.psalter.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Local group settings only. The derived calendars do not need to be persisted. */
class LocalStateStore(context: Context) {
    private val prefs = context.getSharedPreferences("psalter_local", Context.MODE_PRIVATE)

    fun load(): LocalState {
        val raw = prefs.getString(STATE_KEY, null) ?: return LocalState()
        return try {
            val json = JSONObject(raw)
            val array = json.getJSONArray("groups")
            val groups = (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                runCatching {
                    LocalGroup(
                        id = item.getString("id"),
                        name = item.getString("name"),
                        baseYear = item.getInt("baseYear"),
                        startOffset = item.getInt("startOffset"),
                        readerNumber = item.getInt("readerNumber"),
                    )
                }.getOrNull()
            }
            val reminder = json.optJSONObject("reminder")
            LocalState(
                groups = groups,
                activeGroupId = json.optString("activeGroupId").takeUnless { it.isBlank() },
                reminder = ReminderSettings(
                    enabled = reminder?.optBoolean("enabled") ?: false,
                    hour = (reminder?.optInt("hour", 8) ?: 8).coerceIn(0, 23),
                    minute = (reminder?.optInt("minute", 0) ?: 0).coerceIn(0, 59),
                ),
            )
        } catch (_: JSONException) {
            LocalState()
        }
    }

    fun save(state: LocalState) {
        val groups = JSONArray().apply {
            state.groups.forEach { group ->
                put(JSONObject().apply {
                    put("id", group.id)
                    put("name", group.name)
                    put("baseYear", group.baseYear)
                    put("startOffset", group.startOffset)
                    put("readerNumber", group.readerNumber)
                })
            }
        }
        val json = JSONObject().apply {
            put("groups", groups)
            put("activeGroupId", state.activeGroupId.orEmpty())
            put("reminder", JSONObject().apply {
                put("enabled", state.reminder.enabled)
                put("hour", state.reminder.hour)
                put("minute", state.reminder.minute)
            })
        }
        prefs.edit().putString(STATE_KEY, json.toString()).apply()
    }

    var requestedNotificationPermission: Boolean
        get() = prefs.getBoolean("requestedNotifications", false)
        set(value) { prefs.edit().putBoolean("requestedNotifications", value).apply() }

    private companion object {
        const val STATE_KEY = "state_v1"
    }
}
