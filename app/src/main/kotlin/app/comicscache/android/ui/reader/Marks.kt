package app.comicscache.android.ui.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import app.comicscache.android.AppGraph
import app.comicscache.android.ui.common.ConfirmDialog
import app.comicscache.android.ui.common.Field
import app.comicscache.android.ui.common.FormDialog
import app.comicscache.android.ui.theme.LocalComiDex
import app.comicscache.core.api.Annotation
import app.comicscache.core.api.ApiException
import app.comicscache.core.api.Block
import app.comicscache.core.api.ComicsCacheApi
import app.comicscache.core.reading.Annotations
import app.comicscache.core.reading.Spot
import app.comicscache.core.theme.ComiDexTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The highlight colours the server knows, with the ComiDex token each is drawn in. */
private val MARK_TOKENS = listOf("yellow" to "zap-yellow-400", "blue" to "process-cyan-400", "pink" to "process-magenta-500", "green" to "panel-green-500")

/** They come from the Light theme in every theme, so a yellow highlight stays yellow, as in the other readers. */
fun markColors(themes: List<ComiDexTheme>): Map<String, Color> {
    val light = themes.firstOrNull { it.id == "light" } ?: themes.first()
    return MARK_TOKENS.associate { (id, token) -> id to Color(light.color(token).toInt()) }
}

/** Some of a block as it's drawn on the screen: the lines of [layout] between [top] and [bottom], in the layout's own pixels. */
class Piece(val block: Int, val layout: TextLayoutResult?, val origin: Offset, val top: Float, val bottom: Float)

private class Placed(val pieces: List<Piece>, val at: LayoutCoordinates)

/** Words picked out with a long press, or an existing highlight that was tapped. */
data class Picked(val start: Spot, val end: Spot, val highlight: Annotation? = null)

/** The bookmarks and highlights of the open book, and where its text is on the screen. */
@Stable
class Marks(private val bookId: Long, private val api: ComicsCacheApi, private val g: AppGraph, private val scope: CoroutineScope) {
    val colors = markColors(g.themes)

    /** Null until they are loaded; stays null when the server can't be reached or is too old to have them. */
    var items by mutableStateOf<List<Annotation>?>(null)
        private set
    var picked by mutableStateOf<Picked?>(null)

    /** A finger is choosing words, so the menu waits. */
    var choosing by mutableStateOf(false)
    var chapter by mutableIntStateOf(0)
    var blocks by mutableStateOf<List<Block>>(emptyList())

    /** The bookmark on what is showing now, if there is one. */
    var here by mutableStateOf<Annotation?>(null)
        private set

    /** Changes whenever the text moves, for what is drawn over it. */
    var moved by mutableIntStateOf(0)
        private set
    private var pagesShown: List<Int>? = null

    /** The whole reader, which text positions are measured in. */
    var area: LayoutCoordinates? = null
    private val placed = HashMap<Int, Placed>()

    /** Which of the placed groups are on the page being read; the pages beside it are laid out too. */
    var onPage: (Int) -> Boolean = { true }

    /** Text above this (behind the menus) doesn't count as being read. */
    var readTop = 0f

    suspend fun load() {
        try {
            items = api.bookAnnotations(bookId)
            refresh()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // An older server, or no connection: the book reads as usual, without them.
        }
    }

    private fun change(done: String?, block: suspend () -> Unit) {
        picked = null
        scope.launch {
            try {
                block()
                if (done != null) g.say(done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                g.say(if (e is ApiException && e.status == 0) "Bookmarks and highlights need a connection to your server" else g.explain(e))
            }
            load()
        }
    }

    // ------------------------------------------------------------ marking

    fun toggleBookmark(page: Int, isText: Boolean) {
        val there = here
        when {
            there != null && there.note.isNotBlank() -> g.say("This bookmark has a note. Delete it from the list.")
            there != null -> change("Bookmark removed") { api.deleteAnnotation(there.id) }
            isText -> topSpot().let { at -> change("Bookmark added") { api.addBookmark(bookId, chapter, at) } }
            else -> change("Bookmark added") { api.addBookmark(bookId, page) }
        }
    }

    fun highlight(p: Picked, color: String, note: String = "") = change(null) { api.addHighlight(bookId, chapter, p.start, p.end, color, note) }
    fun recolor(a: Annotation, color: String) = change(null) { api.changeAnnotation(a.id, color = color) }
    fun setNote(a: Annotation, note: String) = change(null) { api.changeAnnotation(a.id, note = note) }
    fun delete(a: Annotation) = change("Deleted") { api.deleteAnnotation(a.id) }

    // ------------------------------------------------------------ the open chapter

    /** The open chapter's highlights, each where its words are now. */
    fun highlights(): List<Pair<Annotation, Pair<Spot, Spot>>> =
        items.orEmpty().filter { it.isHighlight && it.page == chapter }.mapNotNull { a -> Annotations.anchor(blocks, a)?.let { a to it } }

    fun bookmarks(): List<Spot> = items.orEmpty().filter { !it.isHighlight && it.page == chapter }.map { Spot(it.startBlock, it.startChar) }

    fun open(chapter: Int, blocks: List<Block>) {
        this.chapter = chapter
        this.blocks = blocks
        picked = null
        // What was placed stays: the chapter may be laid out already, and what leaves the screen calls [forget].
        refresh()
    }

    fun place(group: Int, pieces: List<Piece>, at: LayoutCoordinates) {
        placed[group] = Placed(pieces, at)
    }

    fun forget(group: Int) {
        placed.remove(group)
    }

    /** Comics: the pages on the screen now. */
    fun showing(pages: List<Int>) {
        pagesShown = pages
        refresh()
    }

    /** Works out again whether what is showing has a bookmark. */
    fun refresh() {
        moved++
        val pages = pagesShown
        val marks = items.orEmpty().filter { !it.isHighlight }
        here = if (pages != null) marks.firstOrNull { it.page in pages } else marks.firstOrNull { it.page == chapter && shows(Spot(it.startBlock, it.startChar)) }
    }

    /** Every piece on the page, top to bottom, with where its layout's corner is in the reader. */
    private fun shown(): List<Pair<Piece, Offset>> {
        val root = area?.takeIf { it.isAttached } ?: return emptyList()
        return placed.entries.filter { onPage(it.key) && it.value.at.isAttached }.sortedBy { it.key }.flatMap { (_, p) ->
            val corner = root.localPositionOf(p.at, Offset.Zero)
            p.pieces.map { it to corner + it.origin }
        }.filter { (p, at) -> at.y + p.bottom > 0 && at.y + p.top < root.size.height }
    }

    /** The first place being read. A line counts once its middle shows, as in [shows], so that a new bookmark is seen as set. */
    private fun topSpot(): Spot {
        for ((p, at) in shown()) {
            val from = readTop - at.y
            val l = p.layout
            if (l == null) {
                if ((p.top + p.bottom) / 2 > from) return Spot(p.block, 0) else continue
            }
            val line = (0 until l.lineCount).firstOrNull {
                val middle = (l.getLineTop(it) + l.getLineBottom(it)) / 2
                middle > from && middle >= p.top && middle <= p.bottom
            } ?: continue
            return Spot(p.block, Annotations.chars(l.layoutInput.text.text, l.getLineStart(line)))
        }
        return Spot(0, 0)
    }

    /** How far down its block a place's line is. */
    fun lineTop(s: Spot): Float? = placed.values.firstNotNullOfOrNull { g -> g.pieces.firstOrNull { it.block == s.block }?.layout }?.let { l ->
        l.getLineTop(l.getLineForOffset(Annotations.offset(l.layoutInput.text.text, s.char)))
    }

    /** A point of what [from] covers, as a point of the reader. */
    fun toArea(from: LayoutCoordinates?, p: Offset): Offset {
        val root = area ?: return p
        return if (from != null && from.isAttached && root.isAttached) root.localPositionOf(from, p) else p
    }

    private fun shows(s: Spot): Boolean = shown().any { (p, at) ->
        if (p.block != s.block) return@any false
        val l = p.layout
        val y = if (l == null) (p.top + p.bottom) / 2 else l.getLineForOffset(Annotations.offset(l.layoutInput.text.text, s.char)).let { (l.getLineTop(it) + l.getLineBottom(it)) / 2 }
        y >= p.top && y <= p.bottom && at.y + y > readTop && at.y + y < (area?.size?.height ?: 0)
    }

    // ------------------------------------------------------------ choosing words

    /** The piece of text at, or nearest to, a point of the reader, and the UTF-16 offset there. */
    private fun textAt(p: Offset): Triple<Piece, String, Int>? {
        val texts = shown().filter { it.first.layout != null }
        val (piece, at) = texts.minByOrNull { (piece, at) ->
            val dy = max(0f, max(at.y + piece.top - p.y, p.y - at.y - piece.bottom))
            val dx = max(0f, max(at.x - p.x, p.x - at.x - piece.layout!!.size.width))
            // Side by side, the page under the finger comes before a nearer line on the other page.
            dy + dx * 4
        } ?: return null
        val l = piece.layout!!
        val y = (p.y - at.y).coerceIn(piece.top, max(piece.top, piece.bottom - 1))
        return Triple(piece, l.layoutInput.text.text, l.getOffsetForPosition(Offset(p.x - at.x, y)))
    }

    private fun wordAt(p: Offset): Pair<Spot, Spot>? {
        val (piece, text, offset) = textAt(p) ?: return null
        val w = Annotations.word(text, offset)
        if (w.isEmpty()) return null
        return Spot(piece.block, Annotations.chars(text, w.first)) to Spot(piece.block, Annotations.chars(text, w.last + 1))
    }

    /** Picks the word at a point; returns it, or null when there are no words there. */
    fun pick(p: Offset): Pair<Spot, Spot>? = wordAt(p)?.also { picked = Picked(it.first, it.second) }

    /** Stretches the choice from its first word to the word at a point. */
    fun stretch(first: Pair<Spot, Spot>, p: Offset) {
        val w = wordAt(p) ?: return
        picked = Picked(minOf(first.first, w.first), maxOf(first.second, w.second))
    }

    /** Moves one end of the choice to a point, never past the other. */
    fun moveEnd(start: Boolean, p: Offset) {
        val now = picked ?: return
        val (piece, text, offset) = textAt(p) ?: return
        val s = Spot(piece.block, Annotations.chars(text, offset))
        if (start && s < now.end) picked = now.copy(start = s) else if (!start && s > now.start) picked = now.copy(end = s)
    }

    /** The highlight under a point, the newest when they overlap. */
    fun highlightAt(p: Offset): Picked? {
        val (piece, at) = shown().firstOrNull { (piece, at) ->
            piece.layout != null && p.y in (at.y + piece.top)..(at.y + piece.bottom) && p.x in at.x..(at.x + piece.layout.size.width)
        } ?: return null
        val l = piece.layout!!
        val text = l.layoutInput.text.text
        return highlights().lastOrNull { (_, r) ->
            val part = Annotations.within(r.first, r.second, piece.block, text)
            !part.isEmpty() && lineRects(l, part).any { it.contains(p - at) }
        }?.let { (a, r) -> Picked(r.first, r.second, a) }
    }

    /** Where one end of a passage is in the reader: the bottom of its line. Null when it isn't on the page. */
    fun endPoint(s: Spot, start: Boolean): Offset? = shown().firstNotNullOfOrNull { (p, at) ->
        val l = p.layout
        if (p.block != s.block || l == null) return@firstNotNullOfOrNull null
        val text = l.layoutInput.text.text
        val o = Annotations.offset(text, s.char)
        val line = l.getLineForOffset(if (start) o else (o - 1).coerceAtLeast(0))
        val y = l.getLineBottom(line)
        if (l.getLineTop(line) < p.top - 1 || y > p.bottom + 1) return@firstNotNullOfOrNull null
        // The far edge of the last character, since the offset after it can belong to the next line.
        val x = if (start || o == 0) l.getHorizontalPosition(o, true) else l.getBoundingBox(o - 1).right
        at + Offset(x, y)
    }

    /** The part of a passage that is on the page, in the window, for placing the menu beside it. */
    fun windowRect(p: Picked): IntRect? {
        val root = area?.takeIf { it.isAttached } ?: return null
        val all = shown().flatMap { (piece, at) ->
            val l = piece.layout ?: return@flatMap emptyList()
            val part = Annotations.within(p.start, p.end, piece.block, l.layoutInput.text.text)
            if (part.isEmpty()) emptyList() else lineRects(l, part).filter { it.center.y in piece.top..piece.bottom }.map { it.translate(at) }
        }
        if (all.isEmpty()) return null
        val r = all.reduce { a, b -> Rect(min(a.left, b.left), min(a.top, b.top), max(a.right, b.right), max(a.bottom, b.bottom)) }
        val corner = root.localToWindow(Offset.Zero)
        return IntRect((r.left + corner.x).roundToInt(), (r.top + corner.y).roundToInt(), (r.right + corner.x).roundToInt(), (r.bottom + corner.y).roundToInt())
    }

    fun words(p: Picked): String = Annotations.quote(blocks, p.start, p.end).orEmpty()
}

// ------------------------------------------------------------------ drawing

/** One box for each line of [part] (UTF-16 offsets) of a text. */
private fun lineRects(l: TextLayoutResult, part: IntRange): List<Rect> {
    val end = part.last + 1
    return (l.getLineForOffset(part.first)..l.getLineForOffset(part.last)).mapNotNull { line ->
        val from = max(part.first, l.getLineStart(line))
        val to = min(end, l.getLineEnd(line, visibleEnd = true))
        if (from >= to) null else l.getPathForRange(from, to).getBounds().takeIf { !it.isEmpty }
    }
}

/** Draws the highlights, the chosen words and the bookmarks of one block, whose layout is drawn at the origin. */
internal fun DrawScope.drawMarks(marks: Marks, block: Int, l: TextLayoutResult, selection: Color, ribbon: Color) {
    val text = l.layoutInput.text.text
    for ((a, r) in marks.highlights()) {
        val part = Annotations.within(r.first, r.second, block, text)
        if (part.isEmpty()) continue
        val color = marks.colors[a.color] ?: marks.colors.values.first()
        val dash = if (a.note.isBlank()) null else PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx()))
        for (b in lineRects(l, part)) {
            drawRect(color.copy(alpha = 0.3f), b.topLeft, b.size)
            drawLine(color, b.bottomLeft, b.bottomRight, strokeWidth = 2.dp.toPx(), pathEffect = dash)
        }
    }
    marks.picked?.let { p ->
        val part = Annotations.within(p.start, p.end, block, text)
        if (!part.isEmpty()) for (b in lineRects(l, part)) drawRect(selection.copy(alpha = 0.35f), b.topLeft, b.size)
    }
    for (s in marks.bookmarks()) {
        if (s.block == block) drawRibbon(l.getLineTop(l.getLineForOffset(Annotations.offset(text, s.char))) + 4.dp.toPx(), ribbon)
    }
}

/** A bookmark's ribbon in the margin. */
internal fun DrawScope.drawRibbon(top: Float, color: Color) {
    val left = -14.dp.toPx()
    val w = 8.dp.toPx()
    val h = 18.dp.toPx()
    drawPath(
        Path().apply {
            moveTo(left, top)
            lineTo(left + w, top)
            lineTo(left + w, top + h)
            lineTo(left + w / 2, top + h * 0.7f)
            lineTo(left, top + h)
            close()
        },
        color,
    )
}

// ------------------------------------------------------------------ touch

/**
 * Taps and long presses on the text. A long press picks the word under it, and dragging on picks more. A tap
 * on a highlight opens its menu, a tap beside an open menu closes it, and any other tap goes to [onTap].
 */
internal suspend fun PointerInputScope.readText(marks: Marks?, haptic: HapticFeedback, toArea: (Offset) -> Offset, onTap: (Offset) -> Unit) = awaitEachGesture {
    val down = awaitFirstDown()
    var ended = false
    val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation().also { ended = true } }
    if (up != null) {
        up.consume()
        val hit = if (marks?.picked == null) marks?.highlightAt(toArea(up.position)) else null
        when {
            marks?.picked != null -> marks.picked = null
            hit != null -> marks?.picked = hit
            else -> onTap(up.position)
        }
        return@awaitEachGesture
    }
    // Moved away or taken by scrolling, or there is nothing to mark on this server.
    if (ended || marks?.items == null) return@awaitEachGesture
    val first = marks.pick(toArea(down.position)) ?: return@awaitEachGesture
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    marks.choosing = true
    try {
        while (true) {
            // Before the pager and the list see it, so they stay still.
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val finger = e.changes.firstOrNull { it.id == down.id } ?: break
            e.changes.forEach { it.consume() }
            if (!finger.pressed) break
            if (finger.position != finger.previousPosition) marks.stretch(first, toArea(finger.position))
        }
    } finally {
        marks.choosing = false
    }
}

/** What floats over the text: the two ends of the chosen words, and the menu for them. */
@Composable
internal fun BoxScope.MarkMenu(marks: Marks) {
    val dex = LocalComiDex.current
    val context = LocalContext.current
    var note by remember { mutableStateOf<Picked?>(null) }
    var color by remember { mutableStateOf("yellow") }
    Box(Modifier.matchParentSize().onGloballyPositioned { marks.area = it })
    BackHandler(marks.picked != null) { marks.picked = null }

    val p = marks.picked
    marks.moved // Placed again when the text moves.
    if (p != null) {
        if (p.highlight == null) {
            Handle(marks, p.start, start = true)
            Handle(marks, p.end, start = false)
        }
        val at = marks.windowRect(p)
        if (!marks.choosing && at != null) {
            val gap = with(LocalDensity.current) { (if (p.highlight == null) 28.dp else 8.dp).roundToPx() }
            Popup(remember(at, gap) { Beside(at, gap) }) {
                val shape = RoundedCornerShape(dex.radius("md", 8.dp))
                Column(
                    Modifier.padding(8.dp).widthIn(max = 340.dp).width(IntrinsicSize.Max).clip(shape).background(dex.readerSurface)
                        .border(dex.borderThin, dex.readerTextMuted, shape).padding(8.dp),
                ) {
                    val h = p.highlight
                    if (h != null && h.note.isNotBlank()) {
                        Text(h.note, color = dex.readerText, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for ((id, c) in marks.colors) {
                            Dot(id, c, h?.color == id) {
                                color = id
                                if (h == null) marks.highlight(p, id) else marks.recolor(h, id)
                            }
                        }
                    }
                    Row {
                        TextButton(onClick = { note = p }) { Text(if (h == null || h.note.isBlank()) "ADD NOTE" else "EDIT NOTE", color = dex.readerText) }
                        TextButton(onClick = {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Book", marks.words(p)))
                            marks.picked = null
                        }) { Text("COPY", color = dex.readerText) }
                        if (h != null) TextButton(onClick = { marks.delete(h) }) { Text("DELETE", color = dex.readerText) }
                    }
                }
            }
        }
    }
    note?.let { n ->
        NoteDialog(n.highlight?.note.orEmpty(), onDismiss = { note = null }) { text ->
            val h = n.highlight
            if (h == null) marks.highlight(n, color, text) else marks.setNote(h, text)
        }
    }
}

/** Below the words, or above them when there's no room. */
private class Beside(val words: IntRect, val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (words.center.x - popupContentSize.width / 2).coerceIn(0, max(0, windowSize.width - popupContentSize.width))
        val below = words.bottom + gap
        val y = if (below + popupContentSize.height <= windowSize.height) below else max(0, words.top - popupContentSize.height)
        return IntOffset(x, y)
    }
}

@Composable
private fun Dot(name: String, color: Color, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = "Highlight in $name"; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(color).then(if (on) Modifier.border(3.dp, LocalComiDex.current.readerText, CircleShape) else Modifier))
    }
}

/** A knob under one end of the chosen words, to drag it. */
@Composable
private fun Handle(marks: Marks, s: Spot, start: Boolean) {
    val at = marks.endPoint(s, start) ?: return
    val half = with(LocalDensity.current) { 20.dp.toPx() }
    val lift = with(LocalDensity.current) { 10.dp.toPx() }
    Box(
        Modifier.offset { IntOffset((at.x - half).roundToInt(), at.y.roundToInt()) }.size(40.dp)
            .semantics { contentDescription = if (start) "Start of the highlight" else "End of the highlight" }
            .pointerInput(start) {
                var finger = Offset.Zero
                detectDragGestures(
                    onDragStart = {
                        marks.choosing = true
                        val now = marks.picked
                        finger = (now?.let { p -> marks.endPoint(if (start) p.start else p.end, start) } ?: Offset.Zero) - Offset(0f, lift)
                    },
                    onDragEnd = { marks.choosing = false },
                    onDragCancel = { marks.choosing = false },
                ) { change, by ->
                    change.consume()
                    finger += by
                    marks.moveEnd(start, finger)
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.padding(top = 2.dp).size(18.dp).clip(CircleShape).background(LocalComiDex.current.accentPrimary))
    }
}

// ------------------------------------------------------------------ lists

@Composable
fun NoteDialog(note: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val fields = remember(note) { listOf(Field("note", "Your note", "multiline", note)) }
    FormDialog(if (note.isBlank()) "Add a note" else "Edit note", fields, onDismiss = onDismiss) { onSave(it["note"].orEmpty().trim()) }
}

/** One bookmark or highlight in a list: what it is, its words and note, and what can be done with it. */
@Composable
fun MarkRow(
    a: Annotation,
    isText: Boolean,
    colors: Map<String, Color>,
    openLabel: String,
    onOpen: () -> Unit,
    onNote: (String) -> Unit,
    onDelete: () -> Unit,
    leading: @Composable () -> Unit = {},
) {
    val dex = LocalComiDex.current
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (a.seriesName.isNotBlank()) {
                Text(
                    a.seriesName + if (a.bookNumber.isBlank()) "" else " #${a.bookNumber}",
                    style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (a.bookTitle.isNotBlank()) Text(a.bookTitle, style = MaterialTheme.typography.bodySmall, color = dex.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                listOf(if (a.isHighlight) "Highlight" else "Bookmark", "${if (isText) "Chapter" else "Page"} ${a.page + 1}", a.createdAt.take(10)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = dex.textSecondary,
            )
            if (a.quote.isNotBlank()) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(colors[a.color].takeIf { a.isHighlight } ?: dex.borderSoft))
                    Text(a.quote, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                }
            }
            if (a.note.isNotBlank()) Text(a.note, style = MaterialTheme.typography.bodyMedium, fontStyle = FontStyle.Italic)
            Row {
                TextButton(onClick = onOpen) { Text(openLabel) }
                TextButton(onClick = { editing = true }) { Text(if (a.note.isBlank()) "ADD NOTE" else "EDIT NOTE") }
                TextButton(onClick = { if (a.note.isBlank()) onDelete() else deleting = true }) { Text("DELETE") }
            }
        }
    }
    HorizontalDivider(color = dex.borderSoft)
    if (editing) NoteDialog(a.note, onDismiss = { editing = false }, onSave = onNote)
    if (deleting) ConfirmDialog("Delete it?", "Its note is deleted too.", "Delete", onConfirm = onDelete, onDismiss = { deleting = false }, danger = true)
}

/** Everything marked in the open book. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MarksSheet(marks: Marks, isText: Boolean, onGo: (Annotation) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        val items = marks.items.orEmpty()
        LazyColumn(Modifier.fillMaxWidth()) {
            item { Text("BOOKMARKS AND HIGHLIGHTS", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
            if (items.isEmpty()) {
                item {
                    Text(
                        if (isText) "Nothing marked in this book yet. Tap the ribbon to bookmark your place, or press and hold words to highlight them."
                        else "Nothing marked in this book yet. Tap the ribbon to bookmark a page.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(items, key = { it.id }) { a ->
                MarkRow(a, isText, marks.colors, "GO TO", onOpen = { onGo(a) }, onNote = { marks.setNote(a, it) }, onDelete = { marks.delete(a) })
            }
        }
    }
}
