package org.orderarchive.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class CoreAndSearchTest {

    private fun buildDocx(bodyInnerXml: String, stylesXml: String? = null, extraEntries: Map<String, String> = emptyMap()): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun put(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
            put(
                "[Content_Types].xml",
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                    "</Types>"
            )
            put(
                "_rels/.rels",
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                    "</Relationships>"
            )
            put(
                "word/document.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                    "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
                    "<w:body>$bodyInnerXml<w:sectPr/></w:body></w:document>"
            )
            if (stylesXml != null) {
                put("word/styles.xml", stylesXml)
            }
            for ((k, v) in extraEntries) {
                put(k, v)
            }
        }
        return baos.toByteArray()
    }

    private fun wp(text: String): String =
        "<w:p><w:r><w:t>${text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")}</w:t></w:r></w:p>"

    private fun sampleParagraphs(): List<String> = listOf(
        "КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345",
        "",
        "ПРИКАЗ",
        "",
        "«15» января 2024 г. № 42",
        "",
        "г. Москва",
        "",
        "§ 1",
        "I. По личному составу",
        "1. Рядового Иванова Ивана Ивановича направить в командировку.",
        "Срок командировки 10 суток.",
        "Основание: рапорт от 10.01.2024.",
        "2. Сержанта Петровского Олега Ильича зачислить в списки части.",
        "Основание: предписание от 12.01.2024.",
        "",
        "КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345",
        "",
        "полковник",
        "",
        "И.И. Сидоров"
    )

    @Test
    fun foldNormalizesYoAndCase() {
        assertEquals("елка и еж", Core.fold("  Ёлка и ЁЖ  "))
        assertEquals("иванов", Core.fold("ИВАНОВ"))
    }

    @Test
    fun readLimitEnforcesCap() {
        val data = ByteArray(100) { 1 }
        assertEquals(100, Core.readLimit(ByteArrayInputStream(data), 100L).size)
        try {
            Core.readLimit(ByteArrayInputStream(data), 50L)
            fail("Expected IOException when stream exceeds limit")
        } catch (_: IOException) {
            // expected
        }
    }

    @Test
    fun parseIgnoresHarmlessWordBodyMarkers() {
        val body = buildString {
            append("<w:bookmarkStart w:id=\"0\" w:name=\"_GoBack\"/>")
            append(wp("КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345"))
            append("<w:bookmarkEnd w:id=\"0\"/>")
            append("<w:proofErr w:type=\"spellStart\"/>")
            append(wp("ПРИКАЗ"))
            append("<w:proofErr w:type=\"spellEnd\"/>")
            append("<w:commentRangeStart w:id=\"1\"/>")
            append(wp("«15» января 2024 г. № 42"))
            append("<w:commentRangeEnd w:id=\"1\"/>")
            append("<w:permStart w:id=\"2\"/>")
            append(wp("г. Москва"))
            append("<w:permEnd w:id=\"2\"/>")
            append("<w:sdt><w:sdtPr/><w:sdtContent>")
            append(wp("§ 1"))
            append(wp("1. Рядового Иванова Ивана Ивановича направить в отпуск."))
            append(wp("Основание: рапорт."))
            append("</w:sdtContent></w:sdt>")
            append("<w:customXml w:element=\"meta\"><w:customXmlPr/>")
            append(wp("КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345"))
            append(wp("полковник"))
            append(wp("И.И. Сидоров"))
            append("</w:customXml>")
        }

        val order = Core.parse(buildDocx(body))
        assertFalse("Harmless Word markers must not force manualStructure", order.manualStructure)
        assertEquals("42", order.number)
        assertEquals("г. Москва", order.place)
        assertEquals(1, order.entries.size)
        assertEquals("", order.entries[0].issue)
        assertEquals(1, order.signers.size)
    }

    @Test
    fun parseMarksTablesAndNumberedParagraphsAsManual() {
        val tableBody = wp("КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345") +
            wp("ПРИКАЗ") +
            wp("15 января 2024 г. № 10") +
            "<w:tbl><w:tr><w:tc>${wp("Ячейка")}</w:tc></w:tr></w:tbl>"
        val tableOrder = Core.parse(buildDocx(tableBody))
        assertTrue(tableOrder.manualStructure)

        val numBody = wp("КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345") +
            wp("ПРИКАЗ") +
            wp("15 января 2024 г. № 10") +
            wp("§ 1") +
            "<w:p><w:pPr><w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"1\"/></w:numPr></w:pPr><w:r><w:t>1. Пункт</w:t></w:r></w:p>" +
            wp("Основание: рапорт.") +
            wp("КОМАНДИР ЧАСТИ") + wp("полковник") + wp("И. Иванов")
        val numOrder = Core.parse(buildDocx(numBody))
        assertTrue(numOrder.manualStructure)
    }

    @Test
    fun parseRejectsPathTraversalAndXxe() {
        val traversalDocx = buildDocx(wp("Текст"), extraEntries = mapOf("../evil.txt" to "bad"))
        try {
            Core.parse(traversalDocx)
            fail("Expected IOException for path traversal")
        } catch (_: IOException) {
            // expected
        }

        val xxeBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("word/document.xml"))
                zos.write(
                    "<?xml version=\"1.0\"?><!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><w:document/>"
                        .toByteArray(StandardCharsets.UTF_8)
                )
                zos.closeEntry()
            }
        }.toByteArray()
        try {
            Core.parse(xxeBytes)
            fail("Expected IOException for DOCTYPE/ENTITY")
        } catch (_: IOException) {
            // expected
        }
    }

    @Test
    fun extractSkipsBlankLinesInHeaderAndSigners() {
        val order = Core.fromParagraphs(sampleParagraphs())
        assertFalse(order.manualStructure)
        assertEquals("КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345", order.issuer)
        assertEquals("ПРИКАЗ", order.type)
        assertEquals("«15» января 2024 г. № 42", order.requisites)
        assertEquals("42", order.number)
        assertEquals("г. Москва", order.place)
        assertEquals(2, order.entries.size)
        assertEquals(listOf("I. По личному составу"), order.entries[0].headings)
        assertEquals(2, order.entries[0].lines.size)
        assertEquals("Основание: рапорт от 10.01.2024.", order.entries[0].basis)
        assertEquals("", order.entries[0].issue)
        assertEquals(1, order.signers.size)
        assertEquals(
            listOf("КОМАНДИР ВОЙСКОВОЙ ЧАСТИ 12345", "полковник", "И.И. Сидоров"),
            order.signers[0]
        )
    }

    @Test
    fun extractSupportsExpandedCaseInsensitiveSignersAndStopsAtVerno() {
        val roles = listOf(
            "ВрИО командира войсковой части 12345",
            "ВРИО НАЧАЛЬНИКА ШТАБА",
            "ВрИД командующего объединением",
            "ВРИД начальника управления",
            "Командующий войсками округа",
            "Заместитель руководителя департамента",
            "Директор учреждения",
            "Председатель комиссии"
        )
        for (role in roles) {
            val paras = listOf(
                "ОРГАНИЗАЦИЯ",
                "ПРИКАЗ",
                "10 февраля 2024 г. № 7",
                "г. Казань",
                "§ 1",
                "1. Петрова Петра Петровича поощрить.",
                "Основание: представление.",
                "",
                role,
                "подполковник",
                "А.В. Смирнов",
                "ВЕРНО:",
                "Начальник отдела кадров",
                "майор",
                "Е.Н. Орлова"
            )
            val order = Core.fromParagraphs(paras)
            assertFalse("Role should be recognized without manualStructure: $role", order.manualStructure)
            assertEquals("Expected exactly 1 signer (not verifier) for role: $role", 1, order.signers.size)
            assertEquals(role, order.signers[0][0])
        }
    }

    @Test
    fun extractPreservesBasisStateMachineAndConflictIssues() {
        // Shared basis
        val sharedOrder = Core.fromParagraphs(
            listOf(
                "КОМАНДИР ЧАСТИ", "ПРИКАЗ", "15.01.2024 № 1", "г. Москва",
                "§ 1",
                "1. Первый.",
                "2. Второй.",
                "Основание для всего списка: приказ № 5.",
                "КОМАНДИР ЧАСТИ", "полковник", "И. Иванов"
            )
        )
        assertEquals(2, sharedOrder.entries.size)
        assertEquals("", sharedOrder.entries[0].issue)
        assertEquals("", sharedOrder.entries[1].issue)
        assertEquals("Основание для всего списка: приказ № 5.", sharedOrder.entries[0].basis)
        assertEquals(sharedOrder.entries[0].basisAnchor, sharedOrder.entries[1].basisAnchor)

        // Conflict: individual + shared
        val conflictOrder = Core.fromParagraphs(
            listOf(
                "КОМАНДИР ЧАСТИ", "ПРИКАЗ", "15.01.2024 № 2", "г. Москва",
                "§ 1",
                "1. Первый.",
                "Основание: рапорт 1.",
                "2. Второй.",
                "Основание для всего списка: приказ № 5.",
                "КОМАНДИР ЧАСТИ", "полковник", "И. Иванов"
            )
        )
        assertEquals("Индивидуальное и общее основания конфликтуют", conflictOrder.entries[0].issue)
        assertEquals("", conflictOrder.entries[1].issue)

        // Ambiguous trailing basis
        val ambiguousOrder = Core.fromParagraphs(
            listOf(
                "КОМАНДИР ЧАСТИ", "ПРИКАЗ", "15.01.2024 № 3", "г. Москва",
                "§ 1",
                "1. Первый.",
                "2. Второй.",
                "Основание: рапорт.",
                "КОМАНДИР ЧАСТИ", "полковник", "И. Иванов"
            )
        )
        assertEquals("Неясно, к кому относится основание", ambiguousOrder.entries[0].issue)
        assertEquals("Неясно, к кому относится основание", ambiguousOrder.entries[1].issue)

        // Missing basis & text after basis
        val issueOrder = Core.fromParagraphs(
            listOf(
                "КОМАНДИР ЧАСТИ", "ПРИКАЗ", "15.01.2024 № 4", "г. Москва",
                "§ 1",
                "1. Первый без основания.",
                "§ 2",
                "1. Второй с текстом после основания.",
                "Основание: рапорт.",
                "Хвостовой текст после основания.",
                "КОМАНДИР ЧАСТИ", "полковник", "И. Иванов"
            )
        )
        assertEquals("Нет подтверждённого основания", issueOrder.entries[0].issue)
        assertNull(issueOrder.entries[0].basisAnchor)
        assertEquals("Текст после основания требует сверки", issueOrder.entries[1].issue)
    }

    @Test
    fun draftPrefillsVerifierAndFallsBackToPlaceholders() {
        val order = Core.fromParagraphs(sampleParagraphs())
        val entry = order.entries[0]

        val defaultDraft = Core.draftForEvent(order, entry)
        assertEquals(
            listOf("[должность заверяющего]", "[звание]", "[инициалы и фамилия]"),
            defaultDraft.verifier
        )

        val profile = VerifierProfile(
            position = "Начальник отдела кадров",
            rank = "майор",
            name = "Е.Н. Орлова"
        )
        val prefilledDraft = Core.draftForEvent(order, entry, verifier = profile)
        assertEquals(listOf("Начальник отдела кадров", "майор", "Е.Н. Орлова"), prefilledDraft.verifier)

        val partialProfile = VerifierProfile(position = "Начальник ОК", rank = "", name = "А. Петров")
        val partialDraft = Core.draftFromSelection(order, listOf(entry.anchor), includeHeadings = true, verifier = partialProfile)
        assertEquals(listOf("Начальник ОК", "[звание]", "А. Петров"), partialDraft.verifier)
        assertTrue(partialDraft.body.contains("I. По личному составу"))
    }

    @Test
    fun writeDocxProducesValidOoxmlWithExpectedFormattingAndBreaks() {
        val order = Core.fromParagraphs(sampleParagraphs())
        val draft = Core.draftForEvent(
            order,
            order.entries[0],
            bodyOverride = "1. Назначить Иванова И.И. на должность <тест> & \"кавычки\".",
            verifier = VerifierProfile("Начальник штаба", "подполковник", "В.В. Кузнецов")
        )
        val blocks = Core.draftLayout(draft)
        assertEquals(Core.BlockStyle.TITLE, blocks.first().style)
        assertEquals(Core.Align.CENTER, blocks.first().align)
        assertTrue(blocks.first().keepNext)

        val out = ByteArrayOutputStream()
        Core.writeDocx(blocks, bodyPt = 14f, compact = false, breaks = setOf(3), output = out)
        val docxBytes = out.toByteArray()

        // Inspect ZIP entries and document.xml
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(docxBytes)).use { zis ->
            while (true) {
                val ze = zis.nextEntry ?: break
                entries[ze.name] = String(zis.readBytes(), StandardCharsets.UTF_8)
                zis.closeEntry()
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        val docXml = entries["word/document.xml"]!!
        assertTrue(docXml.contains("Times New Roman"))
        assertTrue(docXml.contains("w:w=\"11906\" w:h=\"16838\""))
        assertTrue(docXml.contains("w:top=\"1134\" w:right=\"567\" w:bottom=\"1134\" w:left=\"1843\""))
        assertTrue(docXml.contains("w:line=\"252\""))
        assertTrue(docXml.contains("w:sz w:val=\"28\""))
        assertTrue(docXml.contains("<w:keepNext/>"))
        assertTrue(docXml.contains("<w:pageBreakBefore/>"))
        assertTrue(docXml.contains("&lt;тест&gt; &amp; &quot;кавычки&quot;"))

        // Compact mode uses line spacing 240
        val compactOut = ByteArrayOutputStream()
        Core.writeDocx(blocks, bodyPt = 12f, compact = true, breaks = emptySet(), output = compactOut)
        val compactEntries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(compactOut.toByteArray())).use { zis ->
            while (true) {
                val ze = zis.nextEntry ?: break
                compactEntries[ze.name] = String(zis.readBytes(), StandardCharsets.UTF_8)
                zis.closeEntry()
            }
        }
        val compactXml = compactEntries["word/document.xml"]!!
        assertTrue(compactXml.contains("w:line=\"240\""))
        assertTrue(compactXml.contains("w:sz w:val=\"24\""))
        assertFalse(compactXml.contains("<w:pageBreakBefore/>"))

        // Round-trip: generated DOCX is parseable by Core.parse
        val reparsed = Core.parse(docxBytes)
        assertTrue(reparsed.paragraphs.any { it.contains("ВЫПИСКА ИЗ ПРИКАЗА") })
        assertTrue(reparsed.paragraphs.any { it.contains("<тест> & \"кавычки\"") })
    }

    @Test
    fun suggestFileNameGeneratesSanitizedSafeNames() {
        val card = OrderCard(
            id = "1",
            name = "Приказ 42.docx",
            requisites = "«15» января 2024 г. № 42",
            date = "2024-01-15",
            searchOnly = false
        )
        assertEquals(
            "Выписка_№42_Иванова.docx",
            Core.suggestFileName(card, "1. Направить Иванова Ивана Ивановича в командировку.", "docx")
        )
        assertEquals(
            "Выписка_№42.pdf",
            Core.suggestFileName(card, "Общий пункт без фамилии.", ".pdf")
        )

        val unsafeCard = OrderCard(
            id = "2",
            name = "../../bad:name*?.docx",
            requisites = "",
            date = "2024-01-15",
            searchOnly = false
        )
        val safe = Core.suggestFileName(unsafeCard, "", "docx")
        assertFalse(safe.contains(".."))
        assertFalse(safe.contains("/"))
        assertFalse(safe.contains(":"))
        assertFalse(safe.contains("*"))
        assertTrue(safe.endsWith(".docx"))
    }

    @Test
    fun searchDatesHandleGuillemetsQuotesAndPartialFilters() {
        assertEquals("2024-01-15", Search.dateFromHeader("от «15» января 2024 г. № 42"))
        assertEquals("2024-01-15", Search.dateFromHeader("\"15\" января 2024 № 42"))
        assertEquals("2024-05-05", Search.dateFromHeader("« 5 » МАЯ 2024 г. № 10"))
        assertEquals("2024-03-08", Search.dateFromHeader("08.03.2024 № 15"))
        assertEquals("", Search.dateFromHeader("31.02.2024 № 15"))

        assertEquals("2024-01-01" to "2024-12-31", Search.parseDateFilter("2024"))
        assertEquals("2024-03-01" to "2024-03-31", Search.parseDateFilter("03.2024"))
        assertEquals("2024-02-01" to "2024-02-29", Search.parseDateFilter("02.2024"))
        assertEquals("2023-02-01" to "2023-02-28", Search.parseDateFilter("02.2023"))
        assertEquals("2024-01-15" to "2024-01-15", Search.parseDateFilter("«15» января 2024 г."))
        assertEquals("2024-01-15" to "2024-01-15", Search.parseDateFilter("\"15\" января 2024"))
        assertEquals("2024-01-01" to "2024-03-31", Search.parseDateFilter("01.2024..03.2024"))
        assertEquals("2023-01-01" to "2024-12-31", Search.parseDateFilter("2023..2024"))
        assertNull(Search.parseDateFilter("2025..2024"))
        assertNull(Search.parseDateFilter("13.2024"))

        val qYear = Search.parse("2024", SearchMode.ORDERS) as SearchQuery.Term
        assertEquals("дата", qYear.field)
        assertEquals("2024-01-01..2024-12-31", qYear.value)

        val qMonth = Search.parse("03.2024", SearchMode.ORDERS) as SearchQuery.Term
        assertEquals("дата", qMonth.field)
        assertEquals("2024-03-01..2024-03-31", qMonth.value)

        val qNumSign = Search.parse("№2024", SearchMode.ORDERS) as SearchQuery.Term
        assertEquals("номер", qNumSign.field)
        assertEquals("2024", qNumSign.value)

        val qQuoted = Search.parse("«15» января 2024 г.", SearchMode.ORDERS) as SearchQuery.Term
        assertEquals("дата", qQuoted.field)
        assertEquals("2024-01-15", qQuoted.value)
    }

    @Test
    fun searchPatronymicsAndSurnameDeclensionsWork() {
        val femininePatronymics = listOf(
            "Смирнова Мария Ильинична",
            "Петрова Анна Никитична",
            "Соколова Ольга Кузьминична",
            "Волкова Елена Фоминична",
            "Морозова Ирина Саввична"
        )
        for (fio in femininePatronymics) {
            val text = "1. Назначить $fio на должность."
            assertEquals("Expected person range for $fio", 1, Search.personRanges(text).size)
            assertEquals(fio, Search.firstPersonName(text))
        }

        // Instrumental -ичом / -ичём
        val inst1 = "Согласовано с Ивановым Сергеем Ильичом по плану."
        val inst2 = "Согласовано с Кузнецовым Олегом Кузьмичём по плану."
        assertEquals(1, Search.personRanges(inst1).size)
        assertEquals(1, Search.personRanges(inst2).size)
        assertTrue(Search.matchesPerson(inst1, "Иванов"))
        assertTrue(Search.matchesPerson(inst2, "Кузнецов"))

        // Declension normalization in personTerms and matchesPerson
        assertTrue("иванов" in Search.personTerms("Иванова"))
        assertTrue("иванов" in Search.personTerms("Иванову"))
        assertTrue("иванов" in Search.personTerms("Ивановой"))
        assertTrue("иванов" in Search.personTerms("Ивановом"))
        assertTrue("иванов" in Search.personTerms("Ивановым"))
        assertTrue("иванов" in Search.personTerms("Иванове"))
        assertTrue("петровский" in Search.personTerms("Петровского"))
        assertTrue("петровский" in Search.personTerms("Петровскому"))
        assertTrue("петровский" in Search.personTerms("Петровским"))
        assertTrue("петровский" in Search.personTerms("Петровской"))
        assertTrue("петровская" in Search.personTerms("Петровской"))
        assertTrue("ковалев" in Search.personTerms("Ковалёвым"))

        val text = "1. Наградить Петровского Сергея Ивановича и Смирновой Марии Ильиничны."
        assertTrue(Search.matchesPerson(text, "Петровский"))
        assertTrue(Search.matchesPerson(text, "Петровский С.И."))
        assertTrue(Search.matchesPerson(text, "Смирнова Мария"))
        assertTrue(Search.matchesPerson(text, "Ильинична"))
        assertFalse(Search.matchesPerson(text, "Наградить"))
        assertTrue(Search.personIndex(text).contains("петровский"))
    }

    @Test
    fun searchHighlightQueryAndSnippetWork() {
        val text = "1. Направить Иванова Ивана Ивановича в командировку, а Петрова Петра Петровича оставить."
        val query = Search.parse("Иванов NOT Петров", SearchMode.PEOPLE)
        assertTrue(query is SearchQuery.Except)
        val marks = Search.highlightQuery(text, query, SearchMode.PEOPLE)
        assertEquals(1, marks.size)
        assertEquals("Иванова Ивана Ивановича", text.substring(marks[0]))

        val prefixQuery = Search.parse("команд*", SearchMode.TEXT)
        val prefixMarks = Search.highlightQuery(text, prefixQuery, SearchMode.TEXT)
        assertEquals(1, prefixMarks.size)
        assertEquals("команд", text.substring(prefixMarks[0]))

        val longText = "А".repeat(150) + "Иванов" + "Б".repeat(150)
        val markStart = 150
        val frag = Fragment(position = 5, event = 5, text = longText, marks = listOf(markStart..(markStart + 5)))
        val snipped = Search.snippet(frag, maxLen = 100)
        assertEquals(5, snipped.position)
        assertTrue(snipped.text.startsWith("…"))
        assertTrue(snipped.text.endsWith("…"))
        assertEquals(1, snipped.marks.size)
        assertEquals("Иванов", snipped.text.substring(snipped.marks[0]))
    }

    @Test
    fun legacyDocRejectsEmptyBytes() {
        try {
            LegacyDoc.read(ByteArray(0))
            fail("Expected IOException for empty DOC bytes")
        } catch (_: IOException) {
            // expected
        }
    }
}
