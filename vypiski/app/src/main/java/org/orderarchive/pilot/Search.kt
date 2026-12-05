package org.orderarchive.pilot

import java.text.BreakIterator
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

object Search {
    private val tokens = Regex("[\\p{L}\\p{M}\\p{N}]+")
    private val numberPattern = Regex("[\\p{L}\\p{N}]+(?:-[\\p{L}\\p{N}]+)*")
    private val peopleSimplePattern = Regex("[\\p{L}\\p{M}. -]+")
    private val booleanOperatorPattern = Regex("\\b(AND|OR|NOT)\\b")

    private const val NAME_WORD = "[А-ЯЁ][а-яё]+(?:-[А-ЯЁ][а-яё]+)?"
    private const val PATRONYMIC =
        "[А-ЯЁ][а-яё]+(?:-[А-ЯЁ][а-яё]+)?(?:ич(?:а|у|ем|ом|ём|е)?|(?:ов|ев|ич)н(?:а|ы|е|у|ой|ою))"

    private val givenFirst = Regex(
        "(?<![А-ЯЁа-яё])$NAME_WORD\\s+$PATRONYMIC\\s+($NAME_WORD)(?![А-ЯЁа-яё])"
    )
    private val surnameFirst = Regex(
        "(?<![А-ЯЁа-яё])($NAME_WORD)\\s+$NAME_WORD\\s+$PATRONYMIC(?![А-ЯЁа-яё])"
    )
    private val initialsFirst = Regex(
        "(?<![А-ЯЁа-яё])[А-ЯЁ]\\.\\s*[А-ЯЁ]\\.\\s*($NAME_WORD)(?![А-ЯЁа-яё])"
    )
    private val surnameWithInitials = Regex(
        "(?<![А-ЯЁа-яё])($NAME_WORD)\\s+[А-ЯЁ]\\.\\s*[А-ЯЁ]\\.(?![А-ЯЁа-яё])"
    )

    private val monthsGenitive = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря"
    )
    private val monthsNominative = listOf(
        "январь", "февраль", "март", "апрель", "май", "июнь",
        "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"
    )
    private val allMonthNames = monthsGenitive + monthsNominative

    private val russianDate = Regex(
        """(?iu)(?:[«"“„']\s*)?(\d{1,2})(?:\s*[»"”']\s*|\s+)(${monthsGenitive.joinToString("|")})\s+(\d{4})"""
    )
    private val russianMonthYear = Regex(
        """(?iu)^(${allMonthNames.joinToString("|")})\s+(\d{4})$"""
    )
    private val numericDate = Regex("""(\d{1,2})\.(\d{1,2})\.(\d{4})""")
    private val numericMonthYear = Regex("""^(\d{1,2})\.(\d{4})$""")
    private val isoDate = Regex("""(\d{4})-(\d{2})-(\d{2})""")
    private val isoMonthYear = Regex("""^(\d{4})-(\d{2})$""")
    private val yearOnly = Regex("""^(19|20)\d{2}$""")

    private val allowedFields = setOf(null, "номер", "дата", "издатель", "файл", "раздел")

    private val declensionSuffixes = listOf(
        "ого", "ому", "ой", "ом", "ем", "ём", "ым", "ую", "ей", "а", "у", "е", "я", "ю"
    )
    private val adjectivalStemSuffixes = setOf("ого", "ому", "ым", "ую")
    private val extraFeminineSuffixes = listOf("ы", "и")
    private val adjectivalMappings = listOf(
        "ского" to listOf("ский", "ская"),
        "скому" to listOf("ский"),
        "ским" to listOf("ский"),
        "ской" to listOf("ский", "ская"),
        "скую" to listOf("ский", "ская"),
        "ская" to listOf("ский"),
        "цкого" to listOf("цкий", "цкая"),
        "цкому" to listOf("цкий"),
        "цким" to listOf("цкий"),
        "цкой" to listOf("цкий", "цкая"),
        "цкую" to listOf("цкий", "цкая"),
        "цкая" to listOf("цкий")
    )

    fun words(text: String): List<String> =
        tokens.findAll(Core.fold(text)).map { it.value }.toList()

    fun number(raw: String): String {
        val folded = Core.fold(raw).removePrefix("№").trim()
        if (folded.isNotEmpty() && folded.all { it in '0'..'9' }) {
            return folded.trimStart('0').ifEmpty { "0" }
        }
        return folded
    }

    fun dateFromHeader(requisites: String): String {
        val prefix = requisites.substringBefore('№')
        return runCatching {
            val ru = russianDate.find(prefix)
            if (ru != null) {
                val day = ru.groupValues[1].toInt()
                val month = monthIndex(ru.groupValues[2])
                val year = ru.groupValues[3].toInt()
                return@runCatching LocalDate.of(year, month, day).toString()
            }
            val num = numericDate.find(prefix)
            if (num != null) {
                val day = num.groupValues[1].toInt()
                val month = num.groupValues[2].toInt()
                val year = num.groupValues[3].toInt()
                return@runCatching LocalDate.of(year, month, day).toString()
            }
            val iso = isoDate.find(prefix)
            if (iso != null) {
                return@runCatching LocalDate.parse(iso.value).toString()
            }
            ""
        }.getOrDefault("")
    }

    fun parseDateFilter(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split("..")
        if (parts.size !in 1..2) return null

        val parsed = parts.map { parseSingleDateBound(it) ?: return null }
        val start = parsed.first().first
        val end = parsed.last().second
        if (start > end) return null
        return start.toString() to end.toString()
    }

    private fun datePart(text: String): String =
        Core.fold(text)
            .removePrefix("от ")
            .removeSuffix(" года")
            .removeSuffix(" г.")
            .removeSuffix(" г")
            .trim()

    private fun monthIndex(rawMonth: String): Int {
        val folded = Core.fold(rawMonth)
        val gen = monthsGenitive.indexOf(folded)
        if (gen >= 0) return gen + 1
        val nom = monthsNominative.indexOf(folded)
        if (nom >= 0) return nom + 1
        throw IllegalArgumentException("Неизвестный месяц: $rawMonth")
    }

    private fun parseSingleDateBound(raw: String): Pair<LocalDate, LocalDate>? {
        val part = datePart(raw)
        if (part.isEmpty()) return null
        return runCatching {
            when {
                isoDate.matches(part) -> {
                    val d = LocalDate.parse(part)
                    d to d
                }
                numericDate.matches(part) -> {
                    val m = numericDate.matchEntire(part)!!
                    val d = LocalDate.of(
                        m.groupValues[3].toInt(),
                        m.groupValues[2].toInt(),
                        m.groupValues[1].toInt()
                    )
                    d to d
                }
                russianDate.matches(part) -> {
                    val m = russianDate.matchEntire(part)!!
                    val d = LocalDate.of(
                        m.groupValues[3].toInt(),
                        monthIndex(m.groupValues[2]),
                        m.groupValues[1].toInt()
                    )
                    d to d
                }
                numericMonthYear.matches(part) -> {
                    val m = numericMonthYear.matchEntire(part)!!
                    val ym = YearMonth.of(m.groupValues[2].toInt(), m.groupValues[1].toInt())
                    ym.atDay(1) to ym.atEndOfMonth()
                }
                isoMonthYear.matches(part) -> {
                    val m = isoMonthYear.matchEntire(part)!!
                    val ym = YearMonth.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())
                    ym.atDay(1) to ym.atEndOfMonth()
                }
                russianMonthYear.matches(part) -> {
                    val m = russianMonthYear.matchEntire(part)!!
                    val ym = YearMonth.of(m.groupValues[2].toInt(), monthIndex(m.groupValues[1]))
                    ym.atDay(1) to ym.atEndOfMonth()
                }
                yearOnly.matches(part) -> {
                    val year = part.toInt()
                    LocalDate.of(year, 1, 1) to LocalDate.of(year, 12, 31)
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun persons(text: String): List<MatchResult> {
        val given = givenFirst.findAll(text).toList()
        val surname = surnameFirst.findAll(text).filter { candidate ->
            given.none { existing ->
                existing.range.first <= candidate.range.last &&
                    candidate.range.first <= existing.range.last
            }
        }
        return (given + surname).sortedBy { it.range.first }
    }

    fun personRanges(text: String): List<IntRange> =
        persons(text).map { it.range }

    fun personIndex(text: String): String {
        val result = LinkedHashSet<String>()
        for (person in persons(text)) {
            result.addAll(personIndexTerms(person))
        }
        return result.joinToString(" ")
    }

    fun personTerms(query: String): List<String> {
        val ws = words(query)
        if (ws.isEmpty()) return emptyList()
        val result = LinkedHashSet<String>()
        for (word in ws) {
            addWordVariants(word, result)
        }
        return result.toList()
    }

    private fun personIndexTerms(person: MatchResult): Set<String> {
        val result = LinkedHashSet<String>()
        val allWords = words(person.value)
        for (w in allWords) {
            addWordVariants(w, result)
            if (w.isNotEmpty()) {
                result.add(w.substring(0, 1))
            }
        }
        return result
    }

    private fun addWordVariants(word: String, out: MutableSet<String>) {
        out.add(word)
        for ((suffix, replacements) in adjectivalMappings) {
            if (word.endsWith(suffix) && word.length - suffix.length >= 2) {
                val stem = word.removeSuffix(suffix)
                for (rep in replacements) {
                    out.add(stem + rep)
                }
            }
        }
        for (suffix in declensionSuffixes) {
            if (word.endsWith(suffix) && word.length - suffix.length >= 2) {
                val stem = word.removeSuffix(suffix)
                out.add(stem)
                if (suffix in adjectivalStemSuffixes && stem.length >= 3) {
                    out.add(stem + "ый")
                    out.add(stem + "ий")
                }
            }
        }
        for (suffix in extraFeminineSuffixes) {
            if (word.endsWith(suffix) && word.length - suffix.length >= 3) {
                out.add(word.removeSuffix(suffix))
            }
        }
    }

    fun matchesPerson(text: String, query: String): Boolean {
        val queryWords = words(query)
        if (queryWords.isEmpty()) return false
        val matchedPersons = persons(text)
        if (matchedPersons.isEmpty()) return false
        val queryVariantSets = queryWords.map { personTerms(it) }
        return matchedPersons.any { person ->
            val indexed = personIndexTerms(person)
            queryVariantSets.all { variants -> variants.any { it in indexed } }
        }
    }

    private fun matchesPersonRanges(text: String, term: SearchQuery.Term): List<IntRange> {
        if (term.field != null) return emptyList()
        val queryWords = words(term.value)
        if (queryWords.isEmpty()) return emptyList()
        val matchedPersons = persons(text)
        if (matchedPersons.isEmpty()) return emptyList()

        return matchedPersons.mapNotNull { person ->
            val matched = when {
                term.phrase -> highlight(person.value, term).isNotEmpty()
                term.prefix -> {
                    val prefix = queryWords.singleOrNull()
                    prefix != null && personIndexTerms(person).any { it.startsWith(prefix) }
                }
                else -> {
                    val indexed = personIndexTerms(person)
                    queryWords.all { qw -> personTerms(qw).any { it in indexed } }
                }
            }
            if (matched) person.range else null
        }
    }

    fun highlight(text: String, term: SearchQuery.Term): List<IntRange> {
        if (term.field != null) return emptyList()
        val queryWords = words(term.value)
        if (queryWords.isEmpty()) return emptyList()

        val allMatches = tokens.findAll(text).toList()
        if (allMatches.isEmpty()) return emptyList()
        val foldedTokens = allMatches.map { Core.fold(it.value) }

        if (!term.prefix) {
            if (foldedTokens.size < queryWords.size) return emptyList()
            val ranges = mutableListOf<IntRange>()
            for (i in 0..(foldedTokens.size - queryWords.size)) {
                var equal = true
                for (j in queryWords.indices) {
                    if (foldedTokens[i + j] != queryWords[j]) {
                        equal = false
                        break
                    }
                }
                if (equal) {
                    ranges.add(allMatches[i].range.first..allMatches[i + queryWords.size - 1].range.last)
                }
            }
            return ranges
        }

        val prefix = queryWords.singleOrNull() ?: return emptyList()
        val ranges = mutableListOf<IntRange>()
        for (i in allMatches.indices) {
            if (foldedTokens[i].startsWith(prefix)) {
                val match = allMatches[i]
                val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
                iterator.setText(match.value)
                var next = iterator.next()
                while (next != BreakIterator.DONE && Core.fold(match.value.take(next)).length < prefix.length) {
                    next = iterator.next()
                }
                val endLen = if (next == BreakIterator.DONE) match.value.length else next
                if (endLen > 0) {
                    ranges.add(match.range.first until (match.range.first + endLen))
                }
            }
        }
        return ranges
    }

    fun highlightQuery(text: String, query: SearchQuery, mode: SearchMode): List<IntRange> {
        val rawRanges = collectHighlightRanges(text, query, mode)
        if (rawRanges.size <= 1) return rawRanges
        val sorted = rawRanges.sortedWith(compareBy<IntRange> { it.first }.thenBy { it.last })
        val merged = mutableListOf<IntRange>()
        for (range in sorted) {
            val prev = merged.lastOrNull()
            if (prev == null || range.first > prev.last) {
                merged.add(range)
            } else {
                merged[merged.lastIndex] = prev.first..maxOf(prev.last, range.last)
            }
        }
        return merged
    }

    private fun collectHighlightRanges(
        text: String,
        query: SearchQuery,
        mode: SearchMode
    ): List<IntRange> = when (query) {
        SearchQuery.All -> emptyList()
        is SearchQuery.Term -> {
            if (mode == SearchMode.PEOPLE && query.field == null) {
                matchesPersonRanges(text, query)
            } else {
                highlight(text, query)
            }
        }
        is SearchQuery.And ->
            collectHighlightRanges(text, query.left, mode) +
                collectHighlightRanges(text, query.right, mode)
        is SearchQuery.Or ->
            collectHighlightRanges(text, query.left, mode) +
                collectHighlightRanges(text, query.right, mode)
        is SearchQuery.Except ->
            collectHighlightRanges(text, query.include, mode)
    }

    fun firstPersonName(text: String): String? {
        persons(text).firstOrNull()?.let { return it.value }
        initialsFirst.find(text)?.let { return it.value }
        surnameWithInitials.find(text)?.let { return it.value }
        return null
    }

    internal fun firstPersonSurname(text: String): String? {
        persons(text).firstOrNull()?.let { return it.groupValues[1] }
        initialsFirst.find(text)?.let { return it.groupValues[1] }
        surnameWithInitials.find(text)?.let { return it.groupValues[1] }
        return null
    }

    fun snippet(fragment: Fragment, maxLen: Int = 210): Fragment {
        val limit = maxLen.coerceAtLeast(20)
        val text = fragment.text
        if (text.length <= limit) return fragment

        val firstMark = fragment.marks.minOfOrNull { it.first } ?: 0
        val lead = (limit / 3).coerceAtMost(70)
        val rawStart = (firstMark - lead).coerceIn(0, text.length - limit)
        val start = if (rawStart > 0 && Character.isLowSurrogate(text[rawStart])) rawStart - 1 else rawStart
        var end = (rawStart + limit).coerceAtMost(text.length)
        if (end < text.length && Character.isLowSurrogate(text[end])) {
            end = (end + 1).coerceAtMost(text.length)
        }

        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        val shiftedMarks = fragment.marks.mapNotNull { range ->
            val s = maxOf(range.first, start)
            val e = minOf(range.last, end - 1)
            if (s > e) null else ((s - start) + prefix.length)..((e - start) + prefix.length)
        }
        return fragment.copy(
            text = prefix + text.substring(start, end) + suffix,
            marks = shiftedMarks
        )
    }

    fun parse(raw: String, mode: SearchMode): SearchQuery {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return SearchQuery.All
        if (trimmed.length > 512) {
            throw IllegalArgumentException("Запрос слишком длинный")
        }

        val withoutNumberSign = trimmed.removePrefix("№").trim()
        if (trimmed.startsWith("№") &&
            numberPattern.matches(withoutNumberSign) &&
            withoutNumberSign.any { it.isDigit() }
        ) {
            return buildTerm(withoutNumberSign, prefix = false, phrase = false, field = "номер")
        }

        if (mode == SearchMode.ORDERS && parseDateFilter(trimmed) != null) {
            return buildTerm(trimmed, prefix = false, phrase = false, field = "дата")
        }

        if (mode == SearchMode.ORDERS &&
            numberPattern.matches(withoutNumberSign) &&
            withoutNumberSign.any { it.isDigit() }
        ) {
            return buildTerm(withoutNumberSign, prefix = false, phrase = false, field = "номер")
        }

        if (mode == SearchMode.PEOPLE &&
            peopleSimplePattern.matches(trimmed) &&
            words(trimmed).size in 2..3 &&
            !booleanOperatorPattern.containsMatchIn(trimmed)
        ) {
            return buildTerm(trimmed, prefix = false, phrase = false, field = null)
        }

        return Parser(trimmed).parse()
    }

    private fun buildTerm(
        text: String,
        prefix: Boolean,
        phrase: Boolean,
        field: String?
    ): SearchQuery.Term {
        if (field !in allowedFields) {
            throw IllegalArgumentException("Неизвестное поле поиска")
        }
        if (text.isBlank()) {
            throw IllegalArgumentException("Введите значение поля")
        }
        if (prefix && (field != null || words(text).singleOrNull() != Core.fold(text) || text.length < 3)) {
            throw IllegalArgumentException("Для префикса введите от трёх букв или цифр и поставьте * в конце")
        }
        if ('*' in text) {
            throw IllegalArgumentException("Звёздочка разрешена только в конце префикса")
        }
        if (field == "номер") {
            val cleaned = text.removePrefix("№").trim()
            if (!numberPattern.matches(cleaned)) {
                throw IllegalArgumentException("Проверьте номер приказа")
            }
            return SearchQuery.Term(value = cleaned, field = field, phrase = false, prefix = false)
        }
        if (field == "дата") {
            val range = parseDateFilter(text)
                ?: throw IllegalArgumentException("Введите дату ДД.ММ.ГГГГ или диапазон от ранней даты к поздней")
            val normalized = if (range.first == range.second) range.first else "${range.first}..${range.second}"
            return SearchQuery.Term(value = normalized, field = field, phrase = false, prefix = false)
        }
        if (field == null && words(text).isEmpty()) {
            throw IllegalArgumentException("Введите текст для поиска")
        }
        return SearchQuery.Term(value = text, field = field, phrase = phrase, prefix = prefix)
    }

    private class Parser(private val input: String) {
        private var position = 0
        private var operands = 0

        private fun peek(): Char? {
            while (position < input.length && input[position].isWhitespace()) {
                position++
            }
            return input.getOrNull(position)
        }

        private fun isOperator(value: String): Boolean {
            peek()
            val end = position + value.length
            if (!input.startsWith(value, position)) return false
            if (end == input.length) return true
            val next = input.getOrNull(end) ?: return false
            return next.isWhitespace() || next == '(' || next == ')'
        }

        private fun take(value: String): Boolean {
            if (!isOperator(value)) return false
            position += value.length
            return true
        }

        fun parse(): SearchQuery {
            val result = parseOr(0)
            if (peek() != null) {
                throw IllegalArgumentException("Проверьте скобки и операторы")
            }
            return result
        }

        private fun parseOr(depth: Int): SearchQuery {
            var result = parseAnd(depth)
            while (take("OR")) {
                result = SearchQuery.Or(result, parseAnd(depth))
            }
            return result
        }

        private fun parseAnd(depth: Int): SearchQuery {
            var result = parseExcept(depth)
            while (true) {
                val ch = peek() ?: break
                if (ch == ')' || isOperator("OR")) break
                take("AND")
                result = SearchQuery.And(result, parseExcept(depth))
            }
            return result
        }

        private fun parseExcept(depth: Int): SearchQuery {
            var result = parseOperand(depth)
            while (take("NOT")) {
                result = SearchQuery.Except(include = result, exclude = parseOperand(depth))
            }
            return result
        }

        private fun parseOperand(depth: Int): SearchQuery {
            if (depth >= 10 || ++operands > 48) {
                throw IllegalArgumentException("Запрос слишком сложный")
            }
            val ch = peek()
            if (ch == null || ch == ')' || isOperator("AND") || isOperator("OR") || isOperator("NOT")) {
                throw IllegalArgumentException("Ожидается значение поиска")
            }
            if (ch == '(') {
                position++
                val inner = parseOr(depth + 1)
                if (peek() != ')') {
                    throw IllegalArgumentException("Закройте скобку")
                }
                position++
                return inner
            }

            val start = position
            while (true) {
                val c = input.getOrNull(position) ?: break
                if (c.isWhitespace() || c in "():\"") break
                position++
            }
            val field = if (input.getOrNull(position) == ':') {
                val f = Core.fold(input.substring(start, position))
                position++
                f
            } else {
                position = start
                null
            }

            val quoted = peek() == '"'
            val rawValue = if (quoted) {
                position++
                val close = input.indexOf('"', position)
                if (close < 0) {
                    throw IllegalArgumentException("Закройте кавычки")
                }
                val value = input.substring(position, close)
                position = close + 1
                value
            } else {
                val valStart = position
                while (true) {
                    val c = input.getOrNull(position) ?: break
                    if (c.isWhitespace() || c in "()\"") break
                    position++
                }
                input.substring(valStart, position)
            }

            val prefix = !quoted && rawValue.endsWith('*')
            val cleanValue = if (prefix) rawValue.dropLast(1) else rawValue
            return buildTerm(cleanValue, prefix = prefix, phrase = quoted, field = field)
        }
    }
}
