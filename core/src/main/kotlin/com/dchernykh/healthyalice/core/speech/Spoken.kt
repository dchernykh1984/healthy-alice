package com.dchernykh.healthyalice.core.speech

/** Makes what a model writes fit to be read aloud. */
object Spoken {
    // Up to the arrows the signs are words: degrees, number, trade mark. From there on they are pictures.
    private val notSpoken = Regex("[*#`_~]|(?![\\u0000-\\u218F])\\p{So}|\\uFE0F|\\u200D")
    private val sentenceEnd = Regex("(?<=[.!?\u2026])\\s+|\\n+")

    /** A voice reads marks of emphasis and pictures out by name. */
    fun clean(text: String) =
        text
            .replace(notSpoken, "")
            .replace(Regex("[ \\t]+"), " ")
            .trim()

    /** A voice refuses a text longer than [limit]: a tale goes to it in pieces, cut between sentences. */
    fun pieces(
        text: String,
        limit: Int,
    ): List<String> {
        val pieces = mutableListOf<String>()
        for (sentence in text.split(sentenceEnd).filter { it.isNotBlank() }.flatMap { it.chunked(limit) }) {
            val last = pieces.lastOrNull()
            if (last != null && last.length + 1 + sentence.length <= limit) {
                pieces[pieces.lastIndex] = "$last $sentence"
            } else {
                pieces += sentence
            }
        }
        return pieces
    }
}
