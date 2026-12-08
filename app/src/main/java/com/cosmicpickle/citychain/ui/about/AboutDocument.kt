package com.cosmicpickle.citychain.ui.about

internal data class AboutSpan(val start: Int, val endExclusive: Int, val url: String? = null)
internal data class AboutParagraph(val text: String, val spans: List<AboutSpan>)
internal data class AboutDocument(val paragraphs: List<AboutParagraph>)

private val inlineMarkup = Regex("\\*\\*(.+?)\\*\\*|\\[([^\\]\\n]+)\\]\\((https?://[^)\\s]+)\\)")

/** The paragraph/strong/link subset used by the bundled documents, not a general Markdown engine. */
internal fun parseAboutMarkdown(source: String): AboutDocument {
    val normalized = source.replace("\r\n", "\n").replace('\r', '\n').trim()
    if (normalized.isEmpty()) return AboutDocument(emptyList())
    return AboutDocument(normalized.split(Regex("\n(?:[ \\t]*\n)+")).map { paragraph ->
        val text = StringBuilder()
        val spans = mutableListOf<AboutSpan>()
        var cursor = 0
        for (match in inlineMarkup.findAll(paragraph)) {
            text.append(paragraph, cursor, match.range.first)
            val start = text.length
            val strong = match.groups[1]?.value
            text.append(strong ?: match.groupValues[2])
            spans.add(AboutSpan(start, text.length, if (strong == null) match.groupValues[3] else null))
            cursor = match.range.last + 1
        }
        text.append(paragraph, cursor, paragraph.length)
        AboutParagraph(text.toString(), spans)
    })
}
