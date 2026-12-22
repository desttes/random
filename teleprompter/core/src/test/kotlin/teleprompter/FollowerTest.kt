package teleprompter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FollowerTest {
    private val text = """
        Most people think they need a big budget to travel through Europe. They don't.
        Last summer I rode my bike from Amsterdam to Budapest, and I spent less than 40 dollars a day.
        [hold up the map] In this video I'll show you the route, the gear, and the mistakes I made along the way.
        First, let's talk about the bike itself. You do not need an expensive one.
    """.trimIndent()
    private val script = Script(text)

    /** Feeds words one at a time as a growing partial, the way the recognizer reports them. */
    private fun Follower.say(s: String) {
        val w = s.split(' ')
        for (i in 1..w.size) partial(w.take(i).joinToString(" "))
        final(s)
    }

    private fun Follower.next() = script.words.getOrNull(wordIndex)?.let { text.substring(it.start, it.end) }

    @Test fun followsEveryWord() {
        val f = Follower(script)
        val spoken = script.tokens.map { it.text }
        for (i in 2..spoken.size) {
            f.partial(spoken.take(i).joinToString(" "))
            assertEquals(i, f.position, "after '${spoken[i - 1]}'")
        }
    }

    @Test fun holdsDuringAdLibThenResumes() {
        val f = Follower(script)
        f.say("most people think they need a big budget to travel through europe")
        val held = f.position
        assertEquals("They", f.next())
        f.say("by the way sorry my neighbor is making some noise and the dog is barking so give me a second")
        assertEquals(held, f.position)
        f.say("okay where was i")
        assertEquals(held, f.position)
        f.say("they don't last summer i rode")
        assertEquals("my", f.next())
    }

    @Test fun adLibInTheMiddleOfASentence() {
        val f = Follower(script)
        f.say("most people think they need")
        f.say("and i was one of those people for a long time to be honest with you")
        assertEquals("a", f.next())
        f.say("a big budget to travel")
        assertEquals("through", f.next())
    }

    @Test fun toleratesMisheardWords() {
        val f = Follower(script)
        f.say("most people think they need a pig budget to travel true europe they don't")
        f.say("last summer i wrote my bike from amsterdam to buddha pest and i spent less than forty dollars a day")
        assertEquals("[hold", text.substring(script.words[f.wordIndex - 4].start).substringBefore(' '))
    }

    @Test fun skippedSentenceCatchesUp() {
        val f = Follower(script)
        f.say("most people think they need a big budget to travel through europe")
        f.say("in this video i'll show you")
        assertEquals("the", f.next())
    }

    @Test fun rereadingALineDoesNotMove() {
        val f = Follower(script)
        f.say("most people think they need a big budget")
        val p = f.position
        f.say("most people think they need a big budget")
        assertEquals(p, f.position)
        f.say("to travel")
        assertEquals("through", f.next())
    }

    @Test fun jumpByHand() {
        val f = Follower(script)
        f.say("most people think they need")
        f.jumpToWord(0)
        assertEquals(0, f.position)
        f.say("most people")
        assertEquals("think", f.next())
    }

    @Test fun numbersAndNotes() {
        assertEquals(listOf("twenty", "twenty", "six"), Script.number("2026"))
        assertEquals(listOf("one", "thousand", "two", "hundred"), Script("1,200").tokens.map { it.text })
        assertEquals(listOf("fifty", "percent"), Script("50%").tokens.map { it.text })
        assertTrue(script.tokens.none { it.text == "map" })
    }

    @Test fun emptyScript() {
        val f = Follower(Script(""))
        f.say("hello there")
        assertEquals(0, f.wordIndex)
    }
}
