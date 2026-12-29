package app.comicscache.core.reading

import app.comicscache.core.api.Annotation
import app.comicscache.core.api.Block

/**
 * A place in a chapter: the block, and how many characters of it come before. Characters are counted in
 * Unicode characters, as the server and its other readers do, not in Kotlin's UTF-16 units.
 */
data class Spot(val block: Int, val char: Int) : Comparable<Spot> {
    override fun compareTo(other: Spot): Int = compareValuesBy(this, other, { it.block }, { it.char })
}

/** Finding bookmarks and highlights in the text of a chapter. The same rules as the server's `annotations.rs`. */
object Annotations {
    /** The words of a block; empty for pictures and rules. */
    fun text(block: Block): String = when (block) {
        is Block.Heading -> block.text
        is Block.Paragraph -> block.text
        is Block.Image, Block.Rule -> ""
    }

    /** How many Unicode characters of [text] come before the UTF-16 [offset]. */
    fun chars(text: String, offset: Int): Int = text.codePointCount(0, offset.coerceIn(0, text.length))

    /** The UTF-16 offset with [chars] Unicode characters before it, or the end when the text is shorter. */
    fun offset(text: String, chars: Int): Int =
        if (chars >= text.codePointCount(0, text.length)) text.length else text.offsetByCodePoints(0, chars.coerceAtLeast(0))

    /** The words from [start] to [end], blocks separated by a line break. Null when the passage isn't in the chapter. */
    fun quote(blocks: List<Block>, start: Spot, end: Spot): String? {
        if (start >= end || start.block < 0 || end.block >= blocks.size) return null
        fun length(b: Int) = text(blocks[b]).let { it.codePointCount(0, it.length) }
        if (start.char !in 0..length(start.block) || end.char !in 0..length(end.block)) return null
        return (start.block..end.block).mapNotNull { b ->
            val t = text(blocks[b])
            val from = if (b == start.block) offset(t, start.char) else 0
            val to = if (b == end.block) offset(t, end.char) else t.length
            t.substring(from, to).ifEmpty { null }
        }.joinToString("\n")
    }

    /**
     * Where a highlight is in the chapter now: where it was saved, or the nearest block with the same words
     * when the text has shifted. Null when the words are gone.
     */
    fun anchor(blocks: List<Block>, a: Annotation): Pair<Spot, Spot>? {
        val start = Spot(a.startBlock, a.startChar)
        val end = Spot(a.endBlock, a.endChar)
        if (quote(blocks, start, end) == a.quote) return start to end
        if (a.quote.isEmpty() || a.startBlock != a.endBlock) return null
        val length = a.quote.codePointCount(0, a.quote.length)
        return blocks.withIndex()
            .mapNotNull { (b, block) ->
                val t = text(block)
                t.indexOf(a.quote).takeIf { it >= 0 }?.let { Spot(b, chars(t, it)) }
            }
            .minByOrNull { kotlin.math.abs(it.block - start.block) }
            ?.let { it to Spot(it.block, it.char + length) }
    }

    /** The part of a passage in one block's [text], in UTF-16 offsets; empty when it has none. */
    fun within(start: Spot, end: Spot, block: Int, text: String): IntRange {
        if (block < start.block || block > end.block) return IntRange.EMPTY
        val from = if (block == start.block) offset(text, start.char) else 0
        val to = if (block == end.block) offset(text, end.char) else text.length
        return from until to
    }

    /** The word at UTF-16 [offset], or the character there when it isn't part of a word. */
    fun word(text: String, offset: Int): IntRange {
        if (text.isEmpty()) return IntRange.EMPTY
        val words = java.text.BreakIterator.getWordInstance().apply { setText(text) }
        val at = offset.coerceIn(0, text.length - 1)
        val end = words.following(at).let { if (it == java.text.BreakIterator.DONE) text.length else it }
        val start = words.previous().let { if (it == java.text.BreakIterator.DONE) 0 else it }
        return start until end
    }
}
