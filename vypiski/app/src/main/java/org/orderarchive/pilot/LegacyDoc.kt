package org.orderarchive.pilot

import org.apache.poi.hwpf.HWPFDocument
import org.apache.poi.hwpf.extractor.WordExtractor
import java.io.ByteArrayInputStream
import java.io.IOException

object LegacyDoc {
    fun read(bytes: ByteArray): Core.Order {
        if (bytes.isEmpty()) {
            throw IOException("В DOC нет читаемого текста")
        }
        return ByteArrayInputStream(bytes).use { input ->
            HWPFDocument(input).use { doc ->
                val range = doc.range
                var hasComplexStructure = false
                for (i in 0 until range.numParagraphs()) {
                    val paragraph = range.getParagraph(i)
                    if (paragraph.isInTable || paragraph.isInList) {
                        hasComplexStructure = true
                        break
                    }
                }

                val extracted = WordExtractor(doc).paragraphText
                val paragraphs = extracted.map { raw ->
                    raw.trimEnd('\r', '\n', '\u0007')
                        .replace('\u000B', '\n')
                }

                if (paragraphs.none { it.isNotBlank() }) {
                    throw IOException("В DOC нет читаемого текста")
                }

                Core.fromParagraphs(paragraphs, manualStructure = hasComplexStructure)
            }
        }
    }
}
