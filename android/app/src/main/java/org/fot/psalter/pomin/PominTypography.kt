package org.fot.psalter.pomin

private val whitespace = Regex("""[\s\p{Z}]+""")
private val separators = Regex("""\s*[,;]+\s*""")
private val prefix = Regex("""(?:[\p{L}]{1,8}\.)+|патриарха|митрополита|протоиерея|иерея|священника|монаха|монахини|младенца|отрока|отроковицы|воина|болящего|болящей|новопреставленного|новопреставленной""", RegexOption.IGNORE_CASE)

internal fun singleLine(value: String): String = value.trim().replace(whitespace, " ")

// Explicit commas let the editor group multi-word entries. Infer boundaries only for plain lists.
internal fun readingNames(value: String): String {
    val text = singleLine(value)
    if (',' in text || ';' in text) {
        return text.split(separators).filter { it.isNotBlank() }.joinToString(", ")
    }
    val words = text.split(' ')
    return buildString {
        var afterName = false
        var afterPrefix = false
        var depth = 0
        for (word in words) {
            val title = prefix.matches(word)
            val name = word.firstOrNull()?.isUpperCase() == true && !title
            if (isNotEmpty()) {
                when {
                    depth == 0 && afterName && (title || name) -> append(", ")
                    afterPrefix -> append('\u00a0')
                    else -> append(' ')
                }
            }
            append(word)
            depth += word.count { it == '(' } - word.count { it == ')' }
            depth = depth.coerceAtLeast(0)
            if (depth == 0 && (name || title)) afterName = name
            afterPrefix = title
        }
    }
}
