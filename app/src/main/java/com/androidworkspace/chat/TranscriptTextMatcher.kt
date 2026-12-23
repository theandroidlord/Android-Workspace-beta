package com.androidworkspace.chat

/**
 * Picks the agent's original Markdown for the reply currently on screen.
 * The screen text is the proof: a candidate is used only if its words match it,
 * so a stale or unrelated transcript can never replace the reply.
 */
internal object TranscriptTextMatcher {
    private const val MIN_SCREEN_COVERED = 0.85
    private const val MIN_CANDIDATE_SHOWN = 0.80
    private const val MIN_WORDS = 4
    private const val MAX_PARTS = 10
    private val WORD = Regex("""[\p{L}\p{N}_]+""")

    /** [responses] are response contents, oldest first. */
    fun match(screenText: String, responses: List<String>): String? {
        val screen = counts(screenText)
        if (screen.values.sum() < MIN_WORDS) return null
        var candidate = ""
        for (part in responses.asReversed().take(MAX_PARTS)) {
            candidate = if (candidate.isEmpty()) part else "$part\n\n$candidate"
            val words = counts(candidate)
            val shared = screen.entries.sumOf { minOf(it.value, words[it.key] ?: 0) }.toDouble()
            if (shared / screen.values.sum() >= MIN_SCREEN_COVERED &&
                shared / words.values.sum() >= MIN_CANDIDATE_SHOWN
            ) {
                return candidate
            }
        }
        return null
    }

    private fun counts(text: String): Map<String, Int> =
        WORD.findAll(text.lowercase()).groupingBy { it.value }.eachCount()
}
