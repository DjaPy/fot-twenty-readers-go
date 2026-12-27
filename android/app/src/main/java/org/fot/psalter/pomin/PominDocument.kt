package org.fot.psalter.pomin

internal val PominReaderNumbers = 1..20

/** The sections and their blocks are in reading order, not in an editable master name list. */
data class PominDocument(
    val title: String,
    val sections: List<PominSection>,
    val readerNames: Map<Int, PominReaderNames>,
) {
    init {
        require(title.isNotBlank()) { "У помина должно быть название." }
        require(sections.map { it.slava } == listOf(1, 2, 3)) {
            "В помине должны быть три славы по порядку: 1, 2, 3."
        }
        val slotLists = sections.flatMap { section -> section.blocks.filterIsInstance<PominBlock.Slots>() }
        require(slotLists.distinctBy { it.list }.size == slotLists.size) {
            "Каждый поимённый список чтецов должен встречаться не более одного раза."
        }
        require(readerNames.keys.all { it in PominReaderNumbers }) { "Номера чтецов: от 1 до 20." }
    }

    /** A missing record leaves a visible empty slot in each list. */
    fun readerAt(number: Int): PominReaderNames {
        require(number in PominReaderNumbers) { "Номер чтеца должен быть от 1 до 20." }
        return readerNames[number] ?: PominReaderNames("", "", "")
    }

    fun editFreeNames(slava: Int, blockId: String, text: String): PominDocument {
        val target = sections.firstOrNull { it.slava == slava }
        require(target?.blocks?.any { it is PominBlock.Names && it.id == blockId } == true) {
            "Этот блок имён нельзя изменить."
        }
        return copy(sections = sections.map { section ->
            if (section.slava != slava) section else section.copy(blocks = section.blocks.map { block ->
                if (block is PominBlock.Names && block.id == blockId) block.copy(text = text) else block
            })
        })
    }

    /** Both lines must be answered; pass an empty string only for an intentionally empty list. */
    fun replaceReader(number: Int, displayName: String, health: String?, repose: String?): PominDocument {
        require(number in PominReaderNumbers) { "Номер чтеца должен быть от 1 до 20." }
        require(displayName.isNotBlank()) { "Укажите имя нового чтеца." }
        require(health != null && (health.isEmpty() || health.isNotBlank())) { "Укажите имена о здравии." }
        require(repose != null && (repose.isEmpty() || repose.isNotBlank())) { "Укажите имена о упокоении." }
        return copy(readerNames = readerNames + (number to PominReaderNames(displayName, health, repose)))
    }

    fun editReaderLines(number: Int, health: String, repose: String): PominDocument {
        val previous = readerAt(number)
        require(health.isEmpty() || health.isNotBlank()) { "Укажите имена о здравии." }
        require(repose.isEmpty() || repose.isNotBlank()) { "Укажите имена об упокоении." }
        return copy(readerNames = readerNames + (number to previous.copy(health = health, repose = repose)))
    }
}

data class PominSection(val slava: Int, val blocks: List<PominBlock>) {
    init {
        require(blocks.all { it.id.isNotBlank() }) { "У каждого блока должен быть идентификатор." }
        require(blocks.distinctBy { it.id }.size == blocks.size) { "В одной славе блоки должны различаться." }
    }
}

sealed interface PominBlock {
    val id: String

    data class Text(override val id: String, val text: String) : PominBlock
    data class Names(override val id: String, val text: String) : PominBlock
    data class Slots(override val id: String, val list: PominList) : PominBlock
}

enum class PominList(internal val jsonName: String) {
    Roster("roster"),
    Health("health"),
    Repose("repose"),
}

data class PominReaderNames(val displayName: String, val health: String, val repose: String) {
    fun line(list: PominList): String = when (list) {
        PominList.Roster -> displayName
        PominList.Health -> health
        PominList.Repose -> repose
    }
}
