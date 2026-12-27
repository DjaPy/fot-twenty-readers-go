package org.fot.psalter.pomin

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PominJsonTest {
    private val fixture = """
        {
          "title":"Полный помин · 2026",
          "sections":[
            {"slava":1,"blocks":[{"id":"opening","kind":"text","text":"  Строка ѣ́ — «пример».\nСледующая строка.  "}]},
            {"slava":2,"blocks":[
              {"id":"seats","kind":"slots","list":"roster"},
              {"id":"heading","kind":"text","text":"2.1. Заголовок (пример)"},
              {"id":"entries","kind":"names","text":" Запись Б,\n  Запись А, Запись Б,"},
              {"id":"health","kind":"slots","list":"health"},
              {"id":"closing","kind":"text","text":"Заключительная строка."}
            ]},
            {"slava":3,"blocks":[{"id":"repose","kind":"slots","list":"repose"}]}
          ],
          "readerNames":{
            "5":{"displayName":"Условный чтец","health":"  Запись 1, Запись 2, ","repose":"Запись 3"},
            "20":{"displayName":"","health":"","repose":"Запись 4"}
          }
        }
    """.trimIndent()

    @Test
    fun `import is lossless and keeps 2 point 1 in source position within slava 2`() {
        val document = PominJson.decode(fixture)
        assertEquals(listOf(1, 2, 3), document.sections.map { it.slava })
        assertEquals(
            PominBlock.Text("opening", "  Строка ѣ́ — «пример».\nСледующая строка.  "),
            document.sections[0].blocks.single(),
        )
        assertEquals(
            listOf(
                PominBlock.Slots("seats", PominList.Roster),
                PominBlock.Text("heading", "2.1. Заголовок (пример)"),
                PominBlock.Names("entries", " Запись Б,\n  Запись А, Запись Б,"),
                PominBlock.Slots("health", PominList.Health),
                PominBlock.Text("closing", "Заключительная строка."),
            ),
            document.sections[1].blocks,
        )
        assertEquals(listOf(PominBlock.Slots("repose", PominList.Repose)), document.sections[2].blocks)
        assertEquals(setOf(5, 20), document.readerNames.keys)
        assertEquals("Условный чтец", document.readerAt(5).line(PominList.Roster))
        assertEquals("  Запись 1, Запись 2, ", document.readerAt(5).line(PominList.Health))
        assertEquals("Запись 4", document.readerAt(20).line(PominList.Repose))
        assertEquals(document, PominJson.decode(PominJson.encode(document)))
    }

    @Test
    fun `encode uses documented field names and stores an atomic replacement`() {
        val document = PominJson.decode(fixture).replaceReader(5, "Новый чтец", " Запись новая,\nЗапись следующая", "")
        val encoded = PominJson.encode(document)
        val root = JSONObject(encoded)
        val slava2 = root.getJSONArray("sections").getJSONObject(1)
        assertEquals(2, slava2.getInt("slava"))
        val roster = slava2.getJSONArray("blocks").getJSONObject(0)
        assertEquals("slots", roster.getString("kind"))
        assertEquals("roster", roster.getString("list"))
        val updated = root.getJSONObject("readerNames").getJSONObject("5")
        assertEquals("Новый чтец", updated.getString("displayName"))
        assertEquals(" Запись новая,\nЗапись следующая", updated.getString("health"))
        assertEquals("", updated.getString("repose"))
        assertEquals(document, PominJson.decode(encoded))
    }

    @Test
    fun `import rejects structural errors instead of guessing missing or coerced content`() {
        val invalidDocuments = listOf(
            fixture.replace("\"slava\":2", "\"slava\":3"),
            fixture.replace("\"slava\":2", "\"slava\":\"2\""),
            fixture.replace("\"list\":\"health\"", "\"list\":\"repose\""),
            fixture.replace("\"list\":\"health\"", "\"list\":\"roster\""),
            fixture.replace("\"list\":\"health\"", "\"list\":\"unknown\""),
            fixture.replace("\"kind\":\"names\"", "\"kind\":\"unknown\""),
            fixture.replace("\"id\":\"entries\"", "\"id\":\"heading\""),
            fixture.replace("\"5\":{", "\"0\":{"),
            fixture.replace("\"5\":{", "\"05\":{"),
            fixture.replace("\"20\":{", "\"21\":{"),
            fixture.replace("\"repose\":\"Запись 3\"", "\"repose\":null"),
            fixture.replace(",\"repose\":\"Запись 3\"", ""),
            "$fixture {}",
        )
        for (raw in invalidDocuments) {
            assertThrows(IllegalArgumentException::class.java) { PominJson.decode(raw) }
        }
    }

    @Test
    fun `decode ignores a leading BOM but never includes raw input in parse errors`() {
        assertEquals(PominJson.decode(fixture), PominJson.decode("\uFEFF$fixture"))
        val error = assertThrows(IllegalArgumentException::class.java) {
            PominJson.decode("{\"служебная запись\":")
        }
        assertTrue(error.message.orEmpty().contains("JSON"))
        assertTrue(!error.toString().contains("служебная запись"))
        assertEquals(null, error.cause)
    }
}
