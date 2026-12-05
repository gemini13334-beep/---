package org.orderarchive.pilot

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.EntityResolver
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException
import kotlin.math.roundToInt

object Core {
    const val PARSER_VERSION = 2

    private const val W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val MAX_ZIP_ENTRIES = 5000
    private const val MAX_UNCOMPRESSED_BYTES = 96L * 1024L * 1024L // 96 MB
    private const val MAX_STYLES_BYTES = 4_000_000L
    private const val MAX_DOCUMENT_BYTES = 6_000_000L

    private val HARMLESS_BODY_ELEMENTS = setOf(
        "sectPr",
        "bookmarkStart",
        "bookmarkEnd",
        "proofErr",
        "commentRangeStart",
        "commentRangeEnd",
        "permStart",
        "permEnd",
        "moveFromRangeStart",
        "moveFromRangeEnd",
        "moveToRangeStart",
        "moveToRangeEnd"
    )

    private val SECTION = Regex("^§\\s*\\d+.*")
    private val SUB = Regex("^[IVXLCDM]+\\.\\s+.*")
    private val ITEM = Regex("^\\d+\\.\\s+.*")
    private val MANUAL_ITEM = Regex("^\\d+(?:\\.\\d+)*[.)](?:\\s|$)")
    private val NUMBER = Regex("№\\s*([\\p{L}\\p{N}-]+)")
    private val YEAR_DIGITS = Regex("\\d{4}")
    private val DATE_REQUISITES = Regex("(?iu)^(?:от\\s+)?[«\"“\\s]*\\d{1,2}\\b.*\\b\\d{4}\\b.*№")
    private val PLACE = Regex("(?iu)^(?:г|с|п|пос|пгт|д|ст|х)\\.\\s*\\S.*")
    private val BASIS = Regex("(?iu)^основани[ея](?:\\s+для\\s+всего\\s+списка)?\\s*:")
    private val SHARED_BASIS = Regex("(?iu)^основани[ея]\\s+для\\s+всего\\s+списка\\s*:")
    private val SINGLE_BASIS = Regex("(?iu)^основани[ея]\\s*:")
    private val LEADING_ROLE = Regex("(?iu)^(?:врио|врид|и\\.\\s*о\\.)\\s+")
    private val SIGNER = Regex(
        "(?iu)^(?:(?:врио|врид|и\\.\\s*о\\.)\\s+)?(?:командир(?:а)?|командующ(?:ий|его)|начальник(?:а)?|заместител[ья]|руководител[ья]|директор(?:а)?|председател[ья])(?:\\s|,|-|$).*$"
    )
    private val SIGNER_NAME = Regex(
        "^(?:(?:\\p{L}\\.\\s*){1,3}[\\p{L}-]+|[\\p{L}-]+\\s+(?:\\p{L}\\.\\s*){1,3}|\\p{Lu}[\\p{Ll}-]+(?:\\s+\\p{Lu}[\\p{L}-]+){1,2})$"
    )
    private val LINE_BREAK = Regex("\\r\\n|\\n|\\r")
    private val UNSAFE_FILENAME_CHARS = Regex("[/\\\\:*?\"<>|\\r\\n\\t\\u0000-\\u001F]+")
    private val MULTI_SEPARATOR = Regex("[\\s_]+")

    private val DEFAULT_VERIFIER = listOf(
        "[должность заверяющего]",
        "[звание]",
        "[инициалы и фамилия]"
    )

    data class Order(
        val paragraphs: List<String>,
        val issuer: String,
        val type: String,
        val requisites: String,
        val number: String,
        val place: String,
        val entries: List<Entry>,
        val signers: List<List<String>>,
        val manualStructure: Boolean
    )

    data class Entry(
        val anchor: Int,
        val section: String,
        val sub: String,
        val context: String,
        val headings: List<String>,
        val lines: List<String>,
        val lineAnchors: List<Int>,
        val basis: String,
        val basisAnchor: Int?,
        val issue: String
    ) {
        fun preview(): String = lines.joinToString("\n")
    }

    data class Draft(
        val header: List<String>,
        val section: String,
        val body: String,
        val basis: String,
        val signers: List<List<String>>,
        val verifier: List<String>
    )

    enum class BlockStyle {
        TITLE,
        HEADER,
        SECTION,
        BODY,
        BODY_FIRST,
        BASIS,
        SIGNER_ROLE,
        SIGNER_RANK,
        SIGNER_NAME,
        VERIFIER_TITLE,
        VERIFIER_LINE
    }

    enum class Align {
        LEFT,
        CENTER,
        RIGHT,
        JUSTIFY
    }

    data class LayoutBlock(
        val text: String,
        val style: BlockStyle,
        val align: Align,
        val spaceBeforePt: Float = 0f,
        val spaceAfterPt: Float = 0f,
        val firstLineIndentPt: Float = 0f,
        val keepNext: Boolean = false
    )

    private class MutableEntry(
        val anchor: Int,
        val section: String,
        val sub: String,
        val context: String,
        val headings: MutableList<String> = mutableListOf(),
        val lines: MutableList<String> = mutableListOf(),
        val lineAnchors: MutableList<Int> = mutableListOf(),
        var basis: String = "",
        var basisAnchor: Int? = null,
        var issue: String = ""
    ) {
        fun toEntry(): Entry = Entry(
            anchor = anchor,
            section = section,
            sub = sub,
            context = context,
            headings = headings.toList(),
            lines = lines.toList(),
            lineAnchors = lineAnchors.toList(),
            basis = basis,
            basisAnchor = basisAnchor,
            issue = issue
        )
    }

    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace('ё', 'е')
            .trim()

    fun readLimit(stream: InputStream, limit: Long = 20_971_520L): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read == -1) return out.toByteArray()
            total += read
            if (total > limit) {
                throw IOException("Слишком большой файл")
            }
            out.write(buf, 0, read)
        }
    }

    fun parse(bytes: ByteArray): Order {
        var stylesXml: String? = null
        var documentXml: String? = null
        val seenNames = HashSet<String>()
        var entryCount = 0
        var totalUncompressed = 0L

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            val buf = ByteArray(8192)
            while (true) {
                val entry = zis.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ZIP_ENTRIES) {
                    throw IOException("Слишком много частей DOCX")
                }
                val name = entry.name
                if (!seenNames.add(name) ||
                    name.startsWith("/") ||
                    name.contains('\\') ||
                    name.split('/').contains("..")
                ) {
                    throw IOException("Повреждённый или слишком большой контейнер DOCX")
                }
                if (entry.size > MAX_UNCOMPRESSED_BYTES) {
                    throw IOException("Повреждённый или слишком большой контейнер DOCX")
                }

                val captureLimit = when (name) {
                    "word/styles.xml" -> MAX_STYLES_BYTES
                    "word/document.xml" -> MAX_DOCUMENT_BYTES
                    else -> null
                }
                if (captureLimit != null && entry.size > captureLimit) {
                    throw IOException(
                        if (name == "word/document.xml") "Нет читаемого текста DOCX"
                        else "Повреждённый или слишком большой контейнер DOCX"
                    )
                }

                val captured = if (captureLimit != null) ByteArrayOutputStream() else null
                var entryRead = 0L
                while (true) {
                    val n = zis.read(buf)
                    if (n == -1) break
                    entryRead += n
                    totalUncompressed += n
                    if (totalUncompressed > MAX_UNCOMPRESSED_BYTES) {
                        throw IOException("Повреждённый или слишком большой контейнер DOCX")
                    }
                    if (captureLimit != null && entryRead > captureLimit) {
                        throw IOException(
                            if (name == "word/document.xml") "Нет читаемого текста DOCX"
                            else "Повреждённый или слишком большой контейнер DOCX"
                        )
                    }
                    captured?.write(buf, 0, n)
                }

                if (name == "word/styles.xml" && captured != null) {
                    stylesXml = captured.toString(StandardCharsets.UTF_8.name())
                } else if (name == "word/document.xml" && captured != null) {
                    documentXml = captured.toString(StandardCharsets.UTF_8.name())
                }
                zis.closeEntry()
            }
        }

        val docXml = documentXml ?: throw IOException("Нет читаемого текста DOCX")
        val doc = parseXml(docXml)
        val body = doc.getElementsByTagNameNS(W, "body").item(0)
            ?: throw IOException("У документа нет тела")

        val stylesMap = HashMap<String, Element>()
        var defaultStyle = ""
        val sXml = stylesXml
        if (sXml != null) {
            val styleNodes = parseXml(sXml).getElementsByTagNameNS(W, "style")
            for (i in 0 until styleNodes.length) {
                val el = styleNodes.item(i) as Element
                if (el.getAttributeNS(W, "type") == "paragraph") {
                    val styleId = el.getAttributeNS(W, "styleId")
                    stylesMap[styleId] = el
                    if (el.getAttributeNS(W, "default") == "1") {
                        defaultStyle = styleId
                    }
                }
            }
        }

        val paragraphs = mutableListOf<String>()
        var manualStructure = false

        fun processElement(el: Element) {
            val ns = el.namespaceURI
            val local = el.localName
            if (ns == W && local == "p") {
                if (hasActiveNumbering(el)) {
                    manualStructure = true
                } else {
                    val styleId = wordValue(el, "pStyle").ifEmpty { defaultStyle }
                    if (numberedStyle(stylesMap, styleId)) {
                        manualStructure = true
                    }
                }
                paragraphs.add(extractNodeText(el))
            } else if (ns == W && local == "tbl") {
                manualStructure = true
                val tableParagraphs = el.getElementsByTagNameNS(W, "p")
                for (i in 0 until tableParagraphs.length) {
                    paragraphs.add(extractNodeText(tableParagraphs.item(i)))
                }
            } else if (ns == W && local == "sdt") {
                var sdtChild = el.firstChild
                while (sdtChild != null) {
                    if (sdtChild.nodeType == Node.ELEMENT_NODE &&
                        sdtChild.namespaceURI == W &&
                        sdtChild.localName == "sdtContent"
                    ) {
                        var contentChild = sdtChild.firstChild
                        while (contentChild != null) {
                            if (contentChild.nodeType == Node.ELEMENT_NODE) {
                                processElement(contentChild as Element)
                            }
                            contentChild = contentChild.nextSibling
                        }
                    }
                    sdtChild = sdtChild.nextSibling
                }
            } else if (ns == W && local == "customXml") {
                var cxChild = el.firstChild
                while (cxChild != null) {
                    if (cxChild.nodeType == Node.ELEMENT_NODE &&
                        !(cxChild.namespaceURI == W && cxChild.localName == "customXmlPr")
                    ) {
                        processElement(cxChild as Element)
                    }
                    cxChild = cxChild.nextSibling
                }
            } else if (local in HARMLESS_BODY_ELEMENTS) {
                // Ignore harmless Word body markers
            } else {
                manualStructure = true
            }
        }

        var bodyChild = body.firstChild
        while (bodyChild != null) {
            if (bodyChild.nodeType == Node.ELEMENT_NODE) {
                processElement(bodyChild as Element)
            }
            bodyChild = bodyChild.nextSibling
        }

        if (paragraphs.isEmpty()) {
            throw IOException("Пустой документ")
        }
        return extract(paragraphs, manualStructure)
    }

    fun fromParagraphs(paragraphs: List<String>, manualStructure: Boolean = false): Order =
        extract(paragraphs.toList(), manualStructure)

    private fun hasActiveNumbering(el: Element): Boolean {
        val numPrNodes = el.getElementsByTagNameNS(W, "numPr")
        if (numPrNodes.length == 0) return false
        for (i in 0 until numPrNodes.length) {
            val numPr = numPrNodes.item(i) as? Element ?: continue
            val numId = wordValue(numPr, "numId")
            if (numId != "0") return true
        }
        return false
    }

    private fun wordValue(element: Element, localName: String): String {
        val node = element.getElementsByTagNameNS(W, localName).item(0) as? Element
        return node?.getAttributeNS(W, "val") ?: ""
    }

    private fun numberedStyle(styles: Map<String, Element>, startStyle: String): Boolean {
        val visited = HashSet<String>()
        var current = startStyle
        while (current.isNotEmpty() && styles.containsKey(current) && visited.add(current)) {
            val el = styles[current] ?: break
            if (hasActiveNumbering(el)) return true
            current = wordValue(el, "basedOn")
        }
        return false
    }

    private fun extractNodeText(node: Node): String {
        val sb = StringBuilder()
        collectText(node, sb)
        return sb.toString()
    }

    private fun collectText(node: Node, sb: StringBuilder) {
        if (node.namespaceURI == W) {
            when (node.localName) {
                "del", "moveFrom", "drawing", "object" -> return
                "t" -> {
                    sb.append(node.textContent)
                    return
                }
                "tab" -> {
                    sb.append('\t')
                    return
                }
                "br", "cr" -> {
                    sb.append('\n')
                    return
                }
            }
        }
        var child = node.firstChild
        while (child != null) {
            collectText(child, sb)
            child = child.nextSibling
        }
    }

    private fun parseXml(xml: String): Document {
        if (xml.contains("<!DOCTYPE", ignoreCase = true) ||
            xml.contains("<!ENTITY", ignoreCase = true) ||
            xml.contains('\u0000')
        ) {
            throw IOException("Неподдерживаемый XML")
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            trySetFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            trySetFeature("http://xml.org/sax/features/external-general-entities", false)
            trySetFeature("http://xml.org/sax/features/external-parameter-entities", false)
            trySetFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }
        val builder = factory.newDocumentBuilder()
        builder.setEntityResolver(EntityResolver { _, _ ->
            throw SAXException("Внешние ссылки запрещены")
        })
        builder.setErrorHandler(object : ErrorHandler {
            override fun warning(exception: SAXParseException) = Unit
            override fun error(exception: SAXParseException) = throw exception
            override fun fatalError(exception: SAXParseException) = throw exception
        })
        val cleaned = xml.removePrefix("\uFEFF")
        return builder.parse(InputSource(StringReader(cleaned)))
    }

    private fun DocumentBuilderFactory.trySetFeature(name: String, value: Boolean) {
        try {
            setFeature(name, value)
        } catch (_: ParserConfigurationException) {
            // Feature not supported by this XML parser implementation
        }
    }

    private fun extract(paragraphs: List<String>, initialManualStructure: Boolean): Order {
        var manualStructure = initialManualStructure
        var issuer = ""
        var type = ""
        var requisites = ""
        var number = ""
        var place = ""

        // Locate requisites among the first 12 non-blank paragraphs before any § section
        var reqIdx = -1
        var nonBlankSeen = 0
        for (i in paragraphs.indices) {
            if (nonBlankSeen >= 12) break
            val trimmed = paragraphs[i].trim()
            if (trimmed.isEmpty()) continue
            if (SECTION.matches(trimmed)) break
            val numMatch = NUMBER.find(trimmed)
            if (numMatch != null && YEAR_DIGITS.containsMatchIn(trimmed)) {
                requisites = trimmed
                number = numMatch.groupValues[1]
                reqIdx = i
                break
            }
            nonBlankSeen++
        }

        // Skip blank paragraphs backwards to find type and issuer
        if (reqIdx > 0) {
            val beforeReq = mutableListOf<String>()
            var k = reqIdx - 1
            while (k >= 0 && beforeReq.size < 2) {
                if (paragraphs[k].isNotBlank()) {
                    beforeReq.add(paragraphs[k])
                }
                k--
            }
            if (beforeReq.size >= 2) {
                type = beforeReq[0]
                issuer = beforeReq[1]
            } else if (beforeReq.size == 1) {
                type = beforeReq[0]
            }
        }

        // Skip blank paragraphs forwards to find place
        var placeIdx = -1
        if (reqIdx >= 0) {
            var k = reqIdx + 1
            while (k < paragraphs.size) {
                val trimmed = paragraphs[k].trim()
                if (trimmed.isNotEmpty()) {
                    if (!SECTION.matches(trimmed) &&
                        !SUB.matches(trimmed) &&
                        !ITEM.matches(trimmed) &&
                        !SIGNER.matches(trimmed)
                    ) {
                        place = trimmed
                        placeIdx = k
                    }
                    break
                }
                k++
            }
        }

        if (reqIdx < 0 || issuer.trim().isEmpty()) {
            manualStructure = true
        }

        val entries = mutableListOf<MutableEntry>()
        val signers = mutableListOf<List<String>>()
        val blockEntries = mutableListOf<MutableEntry>()
        val sectionHeadings = mutableListOf<String>()
        val subHeadings = mutableListOf<String>()

        var currentSection = ""
        var currentSub = ""
        var currentContext = ""
        var sharedBasis = ""
        var sharedBasisAnchor: Int? = null
        var currentEntry: MutableEntry? = null
        var inSigners = false

        var idx = when {
            placeIdx >= 0 -> placeIdx + 1
            reqIdx >= 0 -> reqIdx + 1
            else -> 0
        }

        while (idx < paragraphs.size) {
            val raw = paragraphs[idx]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                idx++
                continue
            }

            if (inSigners && fold(trimmed).startsWith("верно")) {
                break
            }

            if (currentSection.isNotEmpty() || inSigners) {
                val signerMatch = matchSignerAt(paragraphs, idx)
                if (signerMatch != null) {
                    settleBlock(blockEntries, sharedBasis, sharedBasisAnchor)
                    blockEntries.clear()
                    sharedBasis = ""
                    sharedBasisAnchor = null
                    signers.add(signerMatch.lines)
                    inSigners = true
                    currentEntry = null
                    idx = signerMatch.endIndex + 1
                    continue
                }
            }

            if (!inSigners) {
                if (SECTION.matches(trimmed) || (currentSection.isNotEmpty() && SUB.matches(trimmed))) {
                    settleBlock(blockEntries, sharedBasis, sharedBasisAnchor)
                    blockEntries.clear()
                    sharedBasis = ""
                    sharedBasisAnchor = null
                    if (SECTION.matches(trimmed)) {
                        sectionHeadings.clear()
                        currentSection = raw
                        currentSub = ""
                        currentContext = ""
                    } else {
                        currentSub = raw
                    }
                    subHeadings.clear()
                    if (currentSub.isNotEmpty()) {
                        subHeadings.add(currentSub)
                    }
                    currentEntry = null
                } else if (currentSection.isNotEmpty()) {
                    if (ITEM.matches(trimmed)) {
                        val entry = MutableEntry(
                            anchor = idx,
                            section = currentSection,
                            sub = currentSub,
                            context = currentContext
                        )
                        entry.lines.add(raw)
                        entry.lineAnchors.add(idx)
                        entry.headings.addAll(sectionHeadings)
                        entry.headings.addAll(subHeadings)
                        blockEntries.add(entry)
                        entries.add(entry)
                        currentEntry = entry
                    } else if (SHARED_BASIS.containsMatchIn(trimmed)) {
                        if (sharedBasis.isNotEmpty()) {
                            for (e in blockEntries) {
                                e.issue = "Несколько общих оснований"
                            }
                        }
                        sharedBasis = raw
                        sharedBasisAnchor = idx
                        currentEntry = null
                    } else if (SINGLE_BASIS.containsMatchIn(trimmed) && currentEntry != null) {
                        if (currentEntry.basis.isNotEmpty()) {
                            currentEntry.issue = "Несколько оснований"
                        }
                        currentEntry.basis = raw
                        currentEntry.basisAnchor = idx
                    } else if (currentEntry != null && currentEntry.basis.isEmpty()) {
                        currentEntry.lines.add(raw)
                        currentEntry.lineAnchors.add(idx)
                    } else if (currentEntry != null) {
                        currentEntry.issue = "Текст после основания требует сверки"
                    } else if (blockEntries.isEmpty() && !fold(trimmed).startsWith("основани")) {
                        currentContext = if (currentContext.isEmpty()) raw else "$currentContext\n$raw"
                        (if (currentSub.isEmpty()) sectionHeadings else subHeadings).add(raw)
                    }
                }
            }
            idx++
        }

        settleBlock(blockEntries, sharedBasis, sharedBasisAnchor)
        if (signers.isEmpty()) {
            manualStructure = true
        }

        return Order(
            paragraphs = paragraphs,
            issuer = issuer,
            type = type,
            requisites = requisites,
            number = number,
            place = place,
            entries = entries.map { it.toEntry() },
            signers = signers,
            manualStructure = manualStructure
        )
    }

    private data class SignerMatch(val lines: List<String>, val endIndex: Int)

    private fun matchSignerAt(paragraphs: List<String>, startIdx: Int): SignerMatch? {
        val rawFirst = paragraphs[startIdx]
        val firstLines = nonemptyLines(rawFirst)
        if (firstLines.isEmpty()) return null
        if (!isSignerTitle(firstLines[0])) return null

        // Case 1: all 3 lines inside a single paragraph separated by soft line breaks
        if (firstLines.size >= 3 && isSignerTriple(firstLines[0], firstLines[1], firstLines[2])) {
            return SignerMatch(firstLines.subList(0, 3), startIdx)
        }

        // Case 2: 3 separate non-blank paragraphs (skipping blank lines between them)
        val collectedRaw = mutableListOf<String>()
        val collectedClean = mutableListOf<String>()
        var k = startIdx
        var lastConsumed = startIdx
        while (k < paragraphs.size && collectedRaw.size < 3 && k < startIdx + 12) {
            val p = paragraphs[k]
            val c = clean(p)
            if (c.isNotEmpty()) {
                if (collectedRaw.isNotEmpty() && fold(c).startsWith("верно")) {
                    return null
                }
                collectedRaw.add(p)
                collectedClean.add(c)
                lastConsumed = k
            }
            k++
        }
        if (collectedRaw.size < 3) return null
        if (!isSignerTriple(collectedClean[0], collectedClean[1], collectedClean[2])) {
            return null
        }
        return SignerMatch(collectedRaw, lastConsumed)
    }

    private fun isSignerTriple(title: String, rank: String, name: String): Boolean {
        if (!isSignerTitle(title)) return false
        if (rank.length > 100) return false
        if (isSignerTitle(rank)) return false
        if (SECTION.matches(rank) || SUB.matches(rank) || ITEM.matches(rank) || BASIS.containsMatchIn(rank)) {
            return false
        }
        if (SECTION.matches(name) || SUB.matches(name) || ITEM.matches(name) || BASIS.containsMatchIn(name)) {
            return false
        }
        if (SIGNER_NAME.matches(name)) return true
        // For strictly uppercase role titles, also allow concise non-standard name line
        val stripped = LEADING_ROLE.replaceFirst(title.split(LINE_BREAK, 2)[0].trim(), "")
        return stripped == stripped.uppercase(Locale.ROOT) && name.length <= 80 && !isSignerTitle(name)
    }

    private fun settleBlock(
        blockEntries: List<MutableEntry>,
        sharedBasis: String,
        sharedBasisAnchor: Int?
    ) {
        if (blockEntries.isEmpty()) return
        if (sharedBasis.isNotEmpty()) {
            for (entry in blockEntries) {
                if (entry.basis.isNotEmpty()) {
                    entry.issue = "Индивидуальное и общее основания конфликтуют"
                } else if (entry.issue.isEmpty()) {
                    entry.basis = sharedBasis
                    entry.basisAnchor = sharedBasisAnchor
                }
            }
        } else {
            val last = blockEntries.last()
            val earlierMissing = (0 until blockEntries.size - 1).any { blockEntries[it].basis.isEmpty() }
            if (earlierMissing && last.basis.isNotEmpty()) {
                for (entry in blockEntries) {
                    if (entry === last || entry.basis.isEmpty()) {
                        entry.issue = "Неясно, к кому относится основание"
                    }
                }
            }
        }
        for (entry in blockEntries) {
            if (entry.basis.isEmpty() && entry.issue.isEmpty()) {
                entry.issue = "Нет подтверждённого основания"
            }
        }
    }

    fun draftCandidates(order: Order): List<Int> {
        val headerEnd = endOfHeader(order, findRequisites(order))
        val signersStart = startOfSigners(order, headerEnd)
        val result = mutableListOf<Int>()
        for (i in (headerEnd + 1) until signersStart) {
            if (MANUAL_ITEM.containsMatchIn(clean(order.paragraphs[i]))) {
                result.add(i)
            }
        }
        return result
    }

    fun manualItemParagraphs(order: Order, index: Int): List<Int> {
        val list = order.paragraphs
        if (index < 0 || index >= list.size) return emptyList()

        var start = index
        while (start >= 0) {
            val trimmed = list[start].trim()
            if (manualItemBoundary(order, start, trimmed)) return emptyList()
            if (MANUAL_ITEM.containsMatchIn(trimmed)) break
            start--
        }
        if (start < 0) return emptyList()

        val result = mutableListOf(start)
        var basisIdx = -1
        var multipleBases = false

        for (k in (start + 1) until list.size) {
            val trimmed = list[k].trim()
            if (manualItemBoundary(order, k, trimmed) || MANUAL_ITEM.containsMatchIn(trimmed)) {
                break
            }
            if (BASIS.containsMatchIn(trimmed)) {
                if (basisIdx >= 0) multipleBases = true
                basisIdx = k
            } else if (basisIdx < 0 && trimmed.isNotEmpty()) {
                result.add(k)
            }
        }

        if (index != basisIdx && index !in result) return emptyList()

        var resolvedBasis = basisIdx
        val matchedEntry = order.entries.firstOrNull { it.anchor == start }
        if (matchedEntry != null) {
            if (matchedEntry.issue.isNotEmpty()) {
                resolvedBasis = -1
            } else if (basisIdx < 0 && matchedEntry.basisAnchor != null) {
                resolvedBasis = matchedEntry.basisAnchor
            }
        }

        if (!multipleBases && resolvedBasis >= 0) {
            result.add(resolvedBasis)
        }
        return result
    }

    private fun manualItemBoundary(order: Order, index: Int, trimmed: String): Boolean {
        if (SECTION.containsMatchIn(trimmed) || SUB.containsMatchIn(trimmed)) return true
        if (SHARED_BASIS.containsMatchIn(trimmed)) return true
        if (isSignerTitle(trimmed)) {
            if (hasSignerAt(order, index)) return true
            val stripped = LEADING_ROLE.replaceFirst(trimmed.split(LINE_BREAK, 2)[0].trim(), "")
            if (stripped == stripped.uppercase(Locale.ROOT)) return true
        }
        return false
    }

    fun draftFromSelection(
        order: Order,
        indices: List<Int>,
        includeHeadings: Boolean = false,
        verifier: VerifierProfile = VerifierProfile()
    ): Draft {
        val headerEnd = endOfHeader(order, findRequisites(order))
        val signersStart = startOfSigners(order, headerEnd)

        val headerLines = LinkedHashSet<String>()
        for (i in 0..headerEnd) {
            val c = clean(order.paragraphs[i])
            if (c.isNotEmpty() && !isTitle(c)) {
                headerLines.add(c)
            }
        }
        if (headerLines.isEmpty() && order.requisites.isNotEmpty()) {
            headerLines.add(clean(order.requisites))
        }

        val bodies = mutableListOf<String>()
        val bases = mutableListOf<String>()
        var firstIdx = -1
        var section = ""

        for (i in indices.toSortedSet()) {
            if (i < 0 || i >= order.paragraphs.size) {
                throw IllegalArgumentException("Выбранный абзац отсутствует в приказе")
            }
            if (i > headerEnd && i < signersStart) {
                val c = clean(order.paragraphs[i])
                if (c.isNotEmpty() && !isTitle(c) && c !in headerLines) {
                    if (firstIdx < 0) firstIdx = i
                    if (section.isEmpty() && SECTION.containsMatchIn(c)) {
                        section = c
                    } else if (BASIS.containsMatchIn(c)) {
                        bases.add(c)
                    } else {
                        bodies.add(c)
                    }
                }
            }
        }

        if (section.isEmpty() && firstIdx > headerEnd && firstIdx < signersStart) {
            for (k in firstIdx downTo (headerEnd + 1)) {
                val c = clean(order.paragraphs[k])
                if (SECTION.containsMatchIn(c)) {
                    section = c
                    break
                }
            }
        }

        if (includeHeadings && firstIdx >= 0) {
            val entry = order.entries.firstOrNull { it.anchor == firstIdx && it.headings.isNotEmpty() }
            if (entry != null) {
                val prepended = mutableListOf<String>()
                for (h in entry.headings) {
                    val ch = clean(h)
                    if (ch.isNotEmpty() && ch !in bodies) {
                        prepended.add(ch)
                    }
                }
                prepended.addAll(bodies)
                bodies.clear()
                bodies.addAll(prepended)
            }
        }

        val signerBlocks = readSigners(order, signersStart).ifEmpty {
            order.signers
                .map { group -> group.map(::clean).filter { it.isNotEmpty() } }
                .filter { it.isNotEmpty() }
        }

        return Draft(
            header = headerLines.toList(),
            section = section,
            body = bodies.joinToString("\n"),
            basis = bases.joinToString("\n"),
            signers = signerBlocks,
            verifier = resolveVerifier(verifier)
        )
    }

    fun draftForEvent(
        order: Order,
        entry: Entry,
        bodyOverride: String? = null,
        basisOverride: String? = null,
        verifier: VerifierProfile = VerifierProfile()
    ): Draft {
        val base = draftFromSelection(order, emptyList(), includeHeadings = false, verifier = verifier)
        val rawBody = bodyOverride ?: entry.preview()
        val effectiveBody = if (entry.headings.isNotEmpty()) {
            val headingsText = entry.headings.joinToString("\n")
            val cleanHeadings = clean(headingsText)
            if (cleanHeadings.isNotEmpty() && clean(rawBody).startsWith(cleanHeadings)) {
                rawBody
            } else {
                "$headingsText\n$rawBody"
            }
        } else {
            rawBody
        }
        val effectiveBasis = basisOverride ?: entry.basis
        return Draft(
            header = base.header,
            section = clean(entry.section),
            body = effectiveBody,
            basis = effectiveBasis,
            signers = base.signers,
            verifier = resolveVerifier(verifier)
        )
    }

    fun draftLayout(draft: Draft): List<LayoutBlock> {
        if (clean(draft.body).isEmpty()) {
            throw IllegalArgumentException("Введите текст выписки")
        }
        val blocks = mutableListOf<LayoutBlock>()

        blocks.add(
            LayoutBlock(
                text = "ВЫПИСКА ИЗ ПРИКАЗА",
                style = BlockStyle.TITLE,
                align = Align.CENTER,
                spaceBeforePt = 0f,
                spaceAfterPt = 0f,
                firstLineIndentPt = 0f,
                keepNext = true
            )
        )

        for (headerEntry in draft.header) {
            for (line in nonemptyLines(headerEntry)) {
                if (!isTitle(line)) {
                    blocks.add(
                        LayoutBlock(
                            text = line,
                            style = BlockStyle.HEADER,
                            align = Align.CENTER,
                            spaceBeforePt = 0f,
                            spaceAfterPt = 0f,
                            firstLineIndentPt = 0f,
                            keepNext = true
                        )
                    )
                }
            }
        }

        val cleanSection = clean(draft.section)
        if (cleanSection.isNotEmpty()) {
            blocks.add(
                LayoutBlock(
                    text = cleanSection,
                    style = BlockStyle.SECTION,
                    align = Align.CENTER,
                    spaceBeforePt = 24f,
                    spaceAfterPt = 0f,
                    firstLineIndentPt = 0f,
                    keepNext = true
                )
            )
        }

        var isFirstBody = true
        for (line in nonemptyLines(draft.body)) {
            blocks.add(
                LayoutBlock(
                    text = line,
                    style = if (isFirstBody) BlockStyle.BODY_FIRST else BlockStyle.BODY,
                    align = Align.JUSTIFY,
                    spaceBeforePt = if (isFirstBody) 11f else 0f,
                    spaceAfterPt = 0f,
                    firstLineIndentPt = if (MANUAL_ITEM.containsMatchIn(line)) 0f else 35f,
                    keepNext = false
                )
            )
            isFirstBody = false
        }

        for (line in nonemptyLines(draft.basis)) {
            blocks.add(
                LayoutBlock(
                    text = line,
                    style = BlockStyle.BASIS,
                    align = Align.JUSTIFY,
                    spaceBeforePt = 0f,
                    spaceAfterPt = 0f,
                    firstLineIndentPt = 0f,
                    keepNext = false
                )
            )
        }

        for (signerGroup in draft.signers) {
            val lines = signerGroup.flatMap { nonemptyLines(it) }
            for ((i, line) in lines.withIndex()) {
                val isLast = i == lines.lastIndex
                val style = when {
                    i == 0 -> BlockStyle.SIGNER_ROLE
                    isLast -> BlockStyle.SIGNER_NAME
                    else -> BlockStyle.SIGNER_RANK
                }
                val align = if (isLast && i > 0) Align.RIGHT else Align.CENTER
                blocks.add(
                    LayoutBlock(
                        text = line,
                        style = style,
                        align = align,
                        spaceBeforePt = if (i == 0) 21f else 0f,
                        spaceAfterPt = 0f,
                        firstLineIndentPt = 0f,
                        keepNext = !isLast
                    )
                )
            }
        }

        blocks.add(
            LayoutBlock(
                text = "ВЕРНО:",
                style = BlockStyle.VERIFIER_TITLE,
                align = Align.LEFT,
                spaceBeforePt = 22f,
                spaceAfterPt = 0f,
                firstLineIndentPt = 0f,
                keepNext = true
            )
        )

        for (i in 0 until 3) {
            val line = clean(draft.verifier.getOrElse(i) { "" }).ifEmpty { DEFAULT_VERIFIER[i] }
            val isLast = i == 2
            blocks.add(
                LayoutBlock(
                    text = line,
                    style = BlockStyle.VERIFIER_LINE,
                    align = if (isLast) Align.RIGHT else Align.CENTER,
                    spaceBeforePt = 0f,
                    spaceAfterPt = 0f,
                    firstLineIndentPt = 0f,
                    keepNext = !isLast
                )
            )
        }

        return blocks
    }

    fun writeDocx(
        blocks: List<LayoutBlock>,
        bodyPt: Float,
        compact: Boolean,
        breaks: Set<Int>,
        output: OutputStream
    ) {
        val docXml = StringBuilder(
            "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
                "<w:body>"
        )
        for ((index, block) in blocks.withIndex()) {
            docXml.append(renderParagraphXml(block, bodyPt, compact, index in breaks))
        }
        docXml.append(
            "<w:sectPr>" +
                "<w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
                "<w:pgMar w:top=\"1134\" w:right=\"567\" w:bottom=\"1134\" w:left=\"1843\" w:header=\"450\" w:footer=\"450\" w:gutter=\"0\"/>" +
                "</w:sectPr>" +
                "</w:body></w:document>"
        )

        val zos = ZipOutputStream(output)
        putZipEntry(
            zos,
            "[Content_Types].xml",
            "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                "</Types>"
        )
        putZipEntry(
            zos,
            "_rels/.rels",
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                "</Relationships>"
        )
        putZipEntry(zos, "word/document.xml", docXml.toString())
        zos.finish()
        zos.flush()
    }

    fun suggestFileName(card: OrderCard, body: String, extension: String): String {
        val cleanExt = sanitizeSegment(extension.trim().removePrefix(".")).ifEmpty { "docx" }
        val orderNum = NUMBER.find(card.requisites)?.groupValues?.get(1)
            ?: NUMBER.find(card.name)?.groupValues?.get(1)
            ?: ""
        val cleanNum = sanitizeSegment(orderNum)
        val surname = Search.firstPersonSurname(body)?.let(::sanitizeSegment).orEmpty()

        val parts = mutableListOf("Выписка")
        if (cleanNum.isNotEmpty()) {
            parts.add("№$cleanNum")
        }
        if (surname.isNotEmpty()) {
            parts.add(surname)
        }
        if (parts.size == 1) {
            val baseFromCard = sanitizeSegment(
                card.name.substringBeforeLast('.', card.name)
            )
            if (baseFromCard.isNotEmpty()) {
                parts.add(baseFromCard)
            } else if (card.date.isNotBlank()) {
                val cleanDate = sanitizeSegment(card.date)
                if (cleanDate.isNotEmpty()) parts.add(cleanDate)
            }
        }
        val base = parts.joinToString("_").take(80).trimEnd('_', '.')
        val safeBase = base.ifEmpty { "Выписка" }
        return "$safeBase.$cleanExt"
    }

    private fun sanitizeSegment(raw: String): String {
        val stripped = printableText(raw)
            .replace("..", "_")
            .replace(UNSAFE_FILENAME_CHARS, "_")
            .replace(MULTI_SEPARATOR, "_")
            .trim('_', '.', ' ')
        return stripped
    }

    private fun effectiveSpaceBeforePt(block: LayoutBlock, compact: Boolean): Float {
        if (!compact) return block.spaceBeforePt
        return when (block.style) {
            BlockStyle.SECTION -> minOf(block.spaceBeforePt, 10f)
            BlockStyle.BODY_FIRST -> minOf(block.spaceBeforePt, 5f)
            BlockStyle.SIGNER_ROLE -> minOf(block.spaceBeforePt, 8f)
            BlockStyle.VERIFIER_TITLE -> minOf(block.spaceBeforePt, 9f)
            else -> block.spaceBeforePt * 0.45f
        }
    }

    private fun renderParagraphXml(
        block: LayoutBlock,
        bodyPt: Float,
        compact: Boolean,
        pageBreakBefore: Boolean
    ): String {
        val halfPt = (bodyPt * 2f).roundToInt().coerceAtLeast(2)
        val beforeTwips = (effectiveSpaceBeforePt(block, compact) * 20f).roundToInt().coerceAtLeast(0)
        val afterTwips = ((if (compact) block.spaceAfterPt * 0.45f else block.spaceAfterPt) * 20f)
            .roundToInt()
            .coerceAtLeast(0)
        val lineSpacing = if (compact) 240 else 252
        val indentTwips = (block.firstLineIndentPt * 20f).roundToInt().coerceAtLeast(0)
        val jc = when (block.align) {
            Align.LEFT -> "left"
            Align.CENTER -> "center"
            Align.RIGHT -> "right"
            Align.JUSTIFY -> "both"
        }
        val escapedText = escapeXml(printableText(block.text))
            .replace("\t", "</w:t><w:tab/><w:t xml:space=\"preserve\">")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\n", "</w:t><w:br/><w:t xml:space=\"preserve\">")

        return buildString {
            append("<w:p><w:pPr>")
            if (block.keepNext) append("<w:keepNext/>")
            if (pageBreakBefore) append("<w:pageBreakBefore/>")
            append("<w:spacing w:before=\"$beforeTwips\" w:after=\"$afterTwips\" w:line=\"$lineSpacing\" w:lineRule=\"auto\"/>")
            if (indentTwips > 0) {
                append("<w:ind w:firstLine=\"$indentTwips\"/>")
            }
            append("<w:jc w:val=\"$jc\"/>")
            append("</w:pPr><w:r><w:rPr>")
            append("<w:rFonts w:ascii=\"Times New Roman\" w:hAnsi=\"Times New Roman\" w:cs=\"Times New Roman\"/>")
            append("<w:sz w:val=\"$halfPt\"/><w:szCs w:val=\"$halfPt\"/>")
            append("</w:rPr><w:t xml:space=\"preserve\">")
            append(escapedText)
            append("</w:t></w:r></w:p>")
        }
    }

    private fun escapeXml(text: String): String =
        text.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun putZipEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(StandardCharsets.UTF_8))
        zos.closeEntry()
    }

    private fun resolveVerifier(verifier: VerifierProfile): List<String> = listOf(
        clean(verifier.position).ifEmpty { DEFAULT_VERIFIER[0] },
        clean(verifier.rank).ifEmpty { DEFAULT_VERIFIER[1] },
        clean(verifier.name).ifEmpty { DEFAULT_VERIFIER[2] }
    )

    private fun clean(text: String): String =
        printableText(text).replace('\u00A0', ' ').trim()

    private fun printableText(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp == 0x9 || cp == 0xA || cp == 0xD ||
                (cp in 0x20..0xD7FF) ||
                (cp in 0xE000..0xFFFD) ||
                (cp in 0x10000..0x10FFFF)
            ) {
                sb.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    private fun nonemptyLines(text: String): List<String> =
        clean(text).split(LINE_BREAK).map { it.trim() }.filter { it.isNotEmpty() }

    private fun isTitle(text: String): Boolean {
        val folded = fold(text)
        return folded == "приказ" || folded == "выписка из приказа"
    }

    private fun isSignerTitle(text: String): Boolean {
        val firstLine = text.split(LINE_BREAK, 2)[0].trim()
        if (firstLine.isEmpty()) return false
        return SIGNER.matches(firstLine)
    }

    private fun findRequisites(order: Order): Int {
        var nonBlank = 0
        for (i in order.paragraphs.indices) {
            if (nonBlank >= 12) break
            val trimmed = order.paragraphs[i].trim()
            if (SECTION.containsMatchIn(trimmed)) return -1
            if (trimmed.isNotEmpty()) {
                if (DATE_REQUISITES.containsMatchIn(trimmed) ||
                    (order.requisites.isNotEmpty() && trimmed == order.requisites)
                ) {
                    return i
                }
                nonBlank++
            }
        }
        return -1
    }

    private fun endOfHeader(order: Order, reqIdx: Int): Int {
        if (reqIdx < 0) return -1
        for (i in (reqIdx + 1) until order.paragraphs.size) {
            val c = clean(order.paragraphs[i])
            if (c.isNotEmpty()) {
                return if (PLACE.matches(c)) i else reqIdx
            }
        }
        return reqIdx
    }

    private fun startOfSigners(order: Order, headerEnd: Int): Int {
        var sawContent = false
        for (i in (headerEnd + 1) until order.paragraphs.size) {
            val trimmed = order.paragraphs[i].trim()
            if (sawContent && isSignerTitle(trimmed) && hasSignerAt(order, i)) {
                return i
            }
            if ((trimmed.isNotEmpty() && headerEnd >= 0) ||
                SECTION.containsMatchIn(trimmed) ||
                MANUAL_ITEM.containsMatchIn(trimmed) ||
                BASIS.containsMatchIn(trimmed)
            ) {
                sawContent = true
            }
        }
        return order.paragraphs.size
    }

    private fun hasSignerAt(order: Order, index: Int): Boolean {
        val lines = mutableListOf<String>()
        var i = index
        while (i < order.paragraphs.size && i < index + 12 && lines.size < 3) {
            lines.addAll(nonemptyLines(order.paragraphs[i]))
            i++
        }
        return lines.size >= 3 && isSignerTriple(lines[0], lines[1], lines[2])
    }

    private fun readSigners(order: Order, startIdx: Int): List<List<String>> {
        val lines = mutableListOf<String>()
        for (i in startIdx until order.paragraphs.size) {
            for (line in clean(order.paragraphs[i]).split(LINE_BREAK)) {
                val trimmed = line.trim()
                if (fold(trimmed).startsWith("верно")) {
                    return groupSigners(lines)
                }
                if (trimmed.isNotEmpty()) {
                    lines.add(trimmed)
                }
            }
        }
        return groupSigners(lines)
    }

    private fun groupSigners(lines: List<String>): List<List<String>> {
        val groups = mutableListOf<List<String>>()
        var i = 0
        while (i + 2 < lines.size) {
            if (isSignerTriple(lines[i], lines[i + 1], lines[i + 2])) {
                groups.add(listOf(lines[i], lines[i + 1], lines[i + 2]))
                i += 3
            } else {
                i++
            }
        }
        return groups
    }
}
