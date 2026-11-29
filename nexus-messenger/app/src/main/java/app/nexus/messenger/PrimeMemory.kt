package app.nexus.messenger

import java.util.Locale

object PrimeMemory {
    data class Hit(val text: String, val score: Int)
    private fun tokens(text: String): List<String> =
        Regex("[\\p{L}\\p{N}]+").findAll(text.lowercase(Locale.ROOT))
            .map { it.value }.filter { it.length >= 2 }.distinct().toList()
    fun search(query: String, messages: List<String>): List<Hit> {
        val terms = tokens(query)
        if (terms.isEmpty()) return emptyList()
        return messages.mapNotNull { message ->
            val words = tokens(message)
            val score = terms.fold(0) { total, term -> total +
                (if (term in words) 3 else if (term.length >= 4 && words.any { it.startsWith(term) }) 1 else 0)
            }
            if (score > 0) Hit(message, score) else null
        }.sortedByDescending { it.score }.take(50)
    }
}
