package teleprompter

/** One word as shown on screen; [start] and [end] are character offsets into the script. */
data class DisplayWord(val start: Int, val end: Int)

/** One word as spoken. [soft] words can be said several ways, so skipping them is cheap. */
data class Token(val text: String, val word: Int, val soft: Boolean)

/** Splits a script into what is shown and what is expected to be heard. [Bracketed notes] are never expected. */
class Script(val text: String) {
    val words: List<DisplayWord>
    val tokens: List<Token>

    init {
        val w = ArrayList<DisplayWord>()
        val t = ArrayList<Token>()
        val notes = Regex("\\[[^\\]]*\\]").findAll(text).map { it.range }.toList()
        for (m in Regex("\\S+").findAll(text)) {
            w += DisplayWord(m.range.first, m.range.last + 1)
            if (notes.any { m.range.first <= it.last && it.first <= m.range.last }) continue
            t += spoken(m.value).map { (s, soft) -> Token(s, w.lastIndex, soft) }
        }
        words = w
        tokens = t
    }

    companion object {
        private val FILLERS = setOf("uh", "um", "hmm", "mm", "huh", "er", "ah", "unk")

        /** Words from the speech recognizer, cleaned the same way as the script. */
        fun heard(s: String): List<String> =
            s.split(' ').map(::clean).filter { it.isNotEmpty() && it !in FILLERS }

        private fun clean(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

        private fun spoken(raw: String): List<Pair<String, Boolean>> {
            // "1,200" is one number; "well-known" and "and/or" are two words.
            val s = raw.replace(Regex("(?<=\\d),(?=\\d)"), "")
            val out = ArrayList<Pair<String, Boolean>>()
            for (part in Regex("\\d+|[\\p{L}'’]+|[%&]").findAll(s).map { it.value }) {
                when {
                    part[0].isDigit() -> number(part).forEach { out += it to true }
                    part == "%" -> out += "percent" to true
                    part == "&" -> out += "and" to true
                    else -> clean(part).let { if (it.isNotEmpty()) out += it to false }
                }
            }
            if ('$' in s) out += "dollars" to true
            return out
        }

        private val ONES = ("zero one two three four five six seven eight nine ten eleven twelve thirteen " +
            "fourteen fifteen sixteen seventeen eighteen nineteen").split(' ')
        private val TENS = "x x twenty thirty forty fifty sixty seventy eighty ninety".split(' ')

        internal fun number(s: String): List<String> {
            val n = s.toLongOrNull()
            if (n == null || n > 999_999_999) return s.map { ONES[it.digitToInt()] }
            // Years: 1998 is "nineteen ninety eight", 2026 is "twenty twenty six".
            if (s.length == 4 && (n in 1100..1999 || n in 2010..2099) && n % 100 >= 10)
                return cardinal(n / 100) + cardinal(n % 100)
            return cardinal(n)
        }

        private fun cardinal(n: Long): List<String> = when {
            n < 20 -> listOf(ONES[n.toInt()])
            n < 100 -> listOf(TENS[(n / 10).toInt()]) + rest(n % 10)
            n < 1000 -> cardinal(n / 100) + "hundred" + rest(n % 100)
            n < 1_000_000 -> cardinal(n / 1000) + "thousand" + rest(n % 1000)
            else -> cardinal(n / 1_000_000) + "million" + rest(n % 1_000_000)
        }

        private fun rest(n: Long) = if (n == 0L) emptyList() else cardinal(n)
    }
}
