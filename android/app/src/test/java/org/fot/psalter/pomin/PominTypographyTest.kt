package org.fot.psalter.pomin

import org.junit.Assert.assertEquals
import org.junit.Test

class PominTypographyTest {
    @Test fun formatsImportedNames() {
        assertEquals("Анны, Анны, Ива́на, Анны-Марии", readingNames(" Анны\nАнны  Ива́на\tАнны-Марии "))
        assertEquals("Анны, в.\u00a0Петра, н.п.\u00a0Ивана 16.01", readingNames("Анны в.\nПетра н.п. Ивана\n16.01"))
        assertEquals("Анны (Марии), Петра", readingNames("Анны (Марии) Петра"))
    }

    @Test fun respectsEditorPunctuation() {
        assertEquals("Анны Марии, свящ. Ивана, Петра", readingNames("Анны Марии,\n свящ. Ивана ;Петра"))
        assertEquals("", readingNames("   \n"))
    }
}
