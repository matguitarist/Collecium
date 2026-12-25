package io.github.matguitarist.collecium.importing

/** Reads comma-separated text: quotes, doubled quotes and line ends inside them, and spaces before a quote. */
object Csv {
    private const val BYTE_ORDER_MARK = 0xFEFF

    fun rows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var isQuoted = false
        var index = if (text.firstOrNull()?.code == BYTE_ORDER_MARK) 1 else 0

        fun endField() { row += field.toString(); field.setLength(0) }
        fun endRow() {
            endField()
            if (row.size > 1 || row[0].isNotBlank()) rows += row
            row = mutableListOf()
        }
        while (index < text.length) {
            val char = text[index]
            when {
                isQuoted && char == '"' && text.getOrNull(index + 1) == '"' -> { field.append('"'); index++ }
                isQuoted && char == '"' -> isQuoted = false
                isQuoted -> field.append(char)
                char == '"' && field.isBlank() -> { field.setLength(0); isQuoted = true }
                char == ',' -> endField()
                char == '\n' -> endRow()
                char != '\r' -> field.append(char)
            }
            index++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
