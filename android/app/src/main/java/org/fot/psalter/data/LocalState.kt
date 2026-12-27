package org.fot.psalter.data

import java.util.UUID

const val FIRST_LOCAL_YEAR = 2000
const val LAST_LOCAL_YEAR = 2100
const val MAX_GROUP_NAME_LENGTH = 80

data class LocalGroup(
    val id: String,
    val name: String,
    val baseYear: Int,
    val startOffset: Int,
    val readerNumber: Int,
) {
    init {
        require(id.isNotBlank())
        require(name.isNotBlank() && name.length <= MAX_GROUP_NAME_LENGTH)
        require(baseYear in FIRST_LOCAL_YEAR..LAST_LOCAL_YEAR)
        require(startOffset in 1..20 && readerNumber in 1..20)
    }
}

data class ReminderSettings(val enabled: Boolean = false, val hour: Int = 8, val minute: Int = 0) {
    init {
        require(hour in 0..23 && minute in 0..59)
    }
}

data class LocalState(
    val groups: List<LocalGroup> = emptyList(),
    val activeGroupId: String? = null,
    val reminder: ReminderSettings = ReminderSettings(),
) {
    val activeGroup: LocalGroup?
        get() = groups.find { it.id == activeGroupId } ?: groups.firstOrNull()

    fun createGroup(name: String, baseYear: Int, startOffset: Int, readerNumber: Int): LocalState {
        val group = LocalGroup(UUID.randomUUID().toString(), name.trim(), baseYear, startOffset, readerNumber)
        return copy(groups = groups + group, activeGroupId = group.id)
    }

    fun selectGroup(id: String): LocalState = if (groups.any { it.id == id }) copy(activeGroupId = id) else this

    fun deleteGroup(id: String): LocalState {
        val remaining = groups.filterNot { it.id == id }
        val selected = remaining.find { it.id == activeGroupId } ?: remaining.firstOrNull()
        return copy(groups = remaining, activeGroupId = selected?.id)
    }
}
