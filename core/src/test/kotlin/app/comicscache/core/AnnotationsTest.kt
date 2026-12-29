package app.comicscache.core

import app.comicscache.core.api.Annotation
import app.comicscache.core.api.Block
import app.comicscache.core.reading.Annotations
import app.comicscache.core.reading.Spot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnnotationsTest {
    private val blocks = listOf(Block.Heading(1, "One"), Block.Paragraph("A 🚀 flew by.\nIt was late."), Block.Rule, Block.Paragraph("Nobody saw it."))

    @Test
    fun charactersAreUnicodeOnes() {
        val text = "A 🚀 flew"
        assertEquals(4, Annotations.chars(text, text.indexOf("flew")), "the rocket is one character")
        assertEquals(text.indexOf("flew"), Annotations.offset(text, 4))
        assertEquals(text.length, Annotations.offset(text, 99))
        assertEquals("flew", Annotations.quote(blocks, Spot(1, 4), Spot(1, 8)))
    }

    @Test
    fun passagesCrossBlocks() {
        assertEquals("late.\nNobody", Annotations.quote(blocks, Spot(1, 20), Spot(3, 6)))
        assertNull(Annotations.quote(blocks, Spot(1, 4), Spot(1, 4)), "nothing")
        assertNull(Annotations.quote(blocks, Spot(1, 0), Spot(4, 1)), "past the chapter")
        assertNull(Annotations.quote(blocks, Spot(3, 0), Spot(3, 99)), "past the paragraph")
        val text = "Nobody saw it."
        assertEquals(0..5, Annotations.within(Spot(1, 20), Spot(3, 6), 3, text))
        assertEquals(text.indices, Annotations.within(Spot(1, 20), Spot(4, 6), 3, text))
        assertTrue(Annotations.within(Spot(0, 0), Spot(1, 6), 3, text).isEmpty())
    }

    @Test
    fun aHighlightFollowsItsWords() {
        val a = Annotation(kind = "highlight", startBlock = 1, startChar = 4, endBlock = 1, endChar = 8, quote = "flew")
        assertEquals(Spot(1, 4) to Spot(1, 8), Annotations.anchor(blocks, a))
        val shifted = listOf(Block.Paragraph("New first words.")) + blocks
        assertEquals(Spot(2, 4) to Spot(2, 8), Annotations.anchor(shifted, a))
        assertNull(Annotations.anchor(listOf(Block.Paragraph("Something else")), a))
    }

    @Test
    fun wordsAreFound() {
        val text = "It's late, John."
        fun at(i: Int) = text.substring(Annotations.word(text, i))
        assertEquals("It's", at(1))
        assertEquals("late", at(5))
        assertEquals("late", at(8))
        assertEquals("John", at(12))
        assertEquals(".", at(99))
        assertTrue(Annotations.word("", 0).isEmpty())
    }
}
