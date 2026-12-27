package org.fot.psalter.pomin

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** JSON shared with the private import file. Prayer and name strings are never normalized. */
object PominJson {
    fun decode(raw: String): PominDocument {
        // Parser exceptions can quote private data. Report a message that does not include the input.
        val root = try {
            val tokener = JSONTokener(raw.removePrefix("\uFEFF"))
            val value = tokener.nextValue()
            require(value is JSONObject && tokener.nextClean() == '\u0000') { "Некорректный JSON помина." }
            value
        } catch (_: JSONException) {
            throw IllegalArgumentException("Некорректный JSON помина.")
        }
        val sections = root.array("sections").objects("sections").map { section ->
            val slava = section.opt("slava") as? Int ?: invalid("sections.slava")
            val blocks = section.array("blocks").objects("blocks").map { block ->
                val id = block.string("id")
                when (block.string("kind")) {
                    "text" -> PominBlock.Text(id, block.string("text"))
                    "names" -> PominBlock.Names(id, block.string("text"))
                    "slots" -> {
                        val list = block.string("list")
                        PominBlock.Slots(id, PominList.entries.firstOrNull { it.jsonName == list } ?: invalid("list"))
                    }
                    else -> invalid("kind")
                }
            }
            PominSection(slava, blocks)
        }
        val readers = root.opt("readerNames") as? JSONObject ?: invalid("readerNames")
        val readerNames = buildMap {
            for (key in readers.keys()) {
                val number = key.toIntOrNull() ?: invalid("readerNames")
                if (number !in PominReaderNumbers || number.toString() != key) invalid("readerNames")
                val record = readers.opt(key) as? JSONObject ?: invalid("readerNames")
                put(number, PominReaderNames(record.string("displayName"), record.string("health"), record.string("repose")))
            }
        }
        return PominDocument(root.string("title"), sections, readerNames)
    }

    fun encode(document: PominDocument): String {
        val sections = JSONArray()
        for (section in document.sections) {
            val blocks = JSONArray()
            for (block in section.blocks) {
                blocks.put(JSONObject().put("id", block.id).apply {
                    when (block) {
                        is PominBlock.Text -> put("kind", "text").put("text", block.text)
                        is PominBlock.Names -> put("kind", "names").put("text", block.text)
                        is PominBlock.Slots -> put("kind", "slots").put("list", block.list.jsonName)
                    }
                })
            }
            sections.put(JSONObject().put("slava", section.slava).put("blocks", blocks))
        }
        val readerNames = JSONObject()
        for ((number, reader) in document.readerNames.toSortedMap()) {
            readerNames.put(number.toString(), JSONObject()
                .put("displayName", reader.displayName)
                .put("health", reader.health)
                .put("repose", reader.repose))
        }
        return JSONObject().put("title", document.title).put("sections", sections).put("readerNames", readerNames)
            .toString()
    }

    private fun JSONObject.string(key: String): String = opt(key) as? String ?: invalid(key)
    private fun JSONObject.array(key: String): JSONArray = opt(key) as? JSONArray ?: invalid(key)
    private fun JSONArray.objects(key: String): List<JSONObject> =
        (0 until length()).map { opt(it) as? JSONObject ?: invalid(key) }

    private fun invalid(field: String): Nothing =
        throw IllegalArgumentException("Некорректное значение в поле JSON «$field».")
}
