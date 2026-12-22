package teleprompter

/**
 * Tracks the reader's place in a script.
 *
 * On every recognizer update, the last few words heard are aligned backwards from the newest word
 * against the script near the current place. The place moves only when that alignment is strong
 * enough, and longer jumps need more evidence. Anything else is off script, so the place holds.
 */
class Follower(private val script: Script) {
    /** Index of the next token expected. */
    var position = 0
        private set

    private var finished: List<String> = emptyList()
    private val tokens = script.tokens

    /** Index in [Script.words] of the next word to say; equals the word count at the end. */
    val wordIndex: Int
        get() = tokens.getOrNull(position)?.word ?: script.words.size

    /** Text of the utterance in progress. It may be revised by later calls. Returns true if the place moved. */
    fun partial(text: String): Boolean = update(finished + Script.heard(text))

    /** The settled text of an utterance. */
    fun final(text: String): Boolean {
        val all = finished + Script.heard(text)
        val moved = update(all)
        finished = all.takeLast(TAIL)
        return moved
    }

    /** Moves to a word chosen by hand and forgets what was heard before. */
    fun jumpToWord(word: Int) {
        position = tokens.indexOfFirst { it.word >= word }.let { if (it < 0) tokens.size else it }
        finished = emptyList()
    }

    private fun update(all: List<String>): Boolean {
        val heard = all.takeLast(TAIL)
        if (heard.isEmpty()) return false
        var best = NONE
        var bestEnd = -1
        val from = maxOf(0, position - BEHIND)
        val to = minOf(tokens.size, position + AHEAD)
        for (end in from until to) {
            val m = align(heard, end)
            // On a tie prefer the place closest to where we are.
            if (m.score > best.score + 1e-6 ||
                (m.score > best.score - 1e-6 && distance(end) < distance(bestEnd))
            ) {
                best = m
                bestEnd = end
            }
        }
        val step = bestEnd + 1 - position
        if (step <= 0) return false
        val enough = when {
            step <= 3 -> best.matched >= 2 && best.score >= 1.4
            step <= 12 -> best.matched >= 3 && best.score >= 2.3
            else -> best.matched >= 4 && best.score >= 3.4
        }
        if (enough) position = bestEnd + 1
        return enough
    }

    private fun distance(end: Int) = kotlin.math.abs(end + 1 - position)

    private class Match(val score: Double, val matched: Int)

    /**
     * Best alignment whose newest heard word lands on token [end], extended backwards. A path dies as
     * soon as its score reaches zero, so words said before an ad-lib can't vouch for a word after it.
     */
    private fun align(heard: List<String>, end: Int): Match {
        val n = heard.size
        val m = minOf(end + 1, TAIL + 4)
        // score[i][j]: i newest heard words and j script tokens consumed.
        val score = Array(n + 1) { DoubleArray(m + 1) }
        val count = Array(n + 1) { IntArray(m + 1) }
        var best = NONE
        for (i in 1..n) for (j in 1..m) {
            val h = heard[n - i]
            val t = tokens[end - j + 1]
            var s = 0.0
            var c = 0
            fun offer(i0: Int, j0: Int, gain: Double, hits: Int) {
                val first = i0 == 0 && j0 == 0
                if (!first && score[i0][j0] <= 0.0) return
                if (first && hits == 0) return
                val v = score[i0][j0] + gain
                if (v > s) { s = v; c = count[i0][j0] + hits }
            }
            val sim = similarity(h, t.text)
            if (sim > 0) offer(i - 1, j - 1, sim * weight(t.text), 1)
            else offer(i - 1, j - 1, -0.6, 0)
            // One word heard as two ("tele prompter"), or two heard as one.
            if (i >= 2 && t.text.length >= 5 && heard[n - i] + heard[n - i + 1] == t.text)
                offer(i - 2, j - 1, weight(t.text), 1)
            if (j >= 2 && h.length >= 5 && t.text + tokens[end - j + 2].text == h)
                offer(i - 1, j - 2, weight(h), 1)
            offer(i - 1, j, -0.4, 0)
            offer(i, j - 1, if (t.soft) -0.1 else -0.5, 0)
            score[i][j] = s
            count[i][j] = c
            if (s > best.score) best = Match(s, c)
        }
        return best
    }

    companion object {
        private const val TAIL = 7
        private const val BEHIND = 12
        private const val AHEAD = 40
        private val NONE = Match(0.0, 0)

        private val COMMON = ("a an the and or but so of to in on at for with from by as is are was were be been it " +
            "its this that these those i you he she we they my your our me do does did have has had not if then " +
            "there their can will would just like know what when which who how all some up out about").split(' ').toSet()

        private fun weight(w: String) = if (w in COMMON) 0.45 else 1.0

        internal fun similarity(a: String, b: String): Double {
            if (a == b) return 1.0
            if (sound(a) == sound(b)) return 0.8
            val longest = maxOf(a.length, b.length)
            if (minOf(a.length, b.length) < 4) return 0.0
            val d = editDistance(a, b)
            return if (d * 3 <= longest) 1.0 - d.toDouble() / longest else 0.0
        }

        private val HOMOPHONES = listOf("to too two", "for four", "their there theyre", "your youre", "its it's",
            "one won", "know no", "by buy bye", "hear here", "right write", "new knew", "whole hole", "wear where")
            .flatMap { g -> g.split(' ').map { it to g } }.toMap()

        private fun sound(w: String) = HOMOPHONES[w] ?: w

        private fun editDistance(a: String, b: String): Int {
            var prev = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val cur = IntArray(b.length + 1)
                cur[0] = i
                for (j in 1..b.length) cur[j] = minOf(
                    prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                )
                prev = cur
            }
            return prev[b.length]
        }
    }
}
