package app.comicscache.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.comicscache.android.ui.common.Cover
import app.comicscache.android.ui.common.LocalConnection
import app.comicscache.android.ui.common.Note
import app.comicscache.android.ui.common.Screen
import app.comicscache.android.ui.common.act
import app.comicscache.android.ui.common.graph
import app.comicscache.android.ui.reader.MarkRow
import app.comicscache.android.ui.reader.ReadSource
import app.comicscache.android.ui.reader.markColors
import app.comicscache.core.api.Annotation
import app.comicscache.core.api.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** Bookmarks and highlights of every book, newest first, with a search. */
@Composable
fun BookmarksScreen() {
    val c = LocalConnection.current
    val g = graph()
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val colors = remember { markColors(g.themes) }
    var kind by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var items by remember { mutableStateOf<List<Annotation>?>(null) }
    var more by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableIntStateOf(0) }
    // How many are wanted; grows as the list is scrolled.
    var size by remember(kind, text) { mutableIntStateOf(50) }

    LaunchedEffect(kind, text, size, version) {
        if (items != null) delay(300)
        try {
            val all = ArrayList<Annotation>()
            var page = 0
            do {
                val r = c.api.annotations(page++, 50, kind, text.trim())
                all += r.items
                more = page < r.pages
            } while (more && all.size < size)
            items = all.distinctBy { it.id }
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = if (e is ApiException && e.status == 404) "Your server is too old for bookmarks and highlights. Update ComicsCache on the server to use them." else g.explain(e)
        }
    }

    Screen("Bookmarks", onBack = { nav.back() }) { p ->
        Column(Modifier.padding(p).fillMaxSize()) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Search words, notes and books") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((id, label) in listOf("" to "All", "bookmark" to "Bookmarks", "highlight" to "Highlights")) {
                    FilterChip(selected = kind == id, onClick = { kind = id }, label = { Text(label) })
                }
            }
            val list = items
            val failed = error
            when {
                failed != null -> Note(failed)
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                list.isEmpty() -> Note(
                    if (text.isNotBlank() || kind.isNotEmpty()) "Nothing matches."
                    else "Nothing marked yet. While reading, tap the ribbon to bookmark your place. In EPUB and MOBI books, press and hold words to highlight them.",
                )
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.id }) { a ->
                        MarkRow(
                            a, a.isText, colors, "OPEN",
                            onOpen = { nav.read(if (c.offline.isSaved(a.bookId)) ReadSource.OFFLINE else ReadSource.SERVER, a.bookId.toString(), a.id) },
                            onNote = { note -> scope.act(g, "Saved", after = { version++ }) { c.api.changeAnnotation(a.id, note = note) } },
                            onDelete = { scope.act(g, "Deleted", after = { version++ }) { c.api.deleteAnnotation(a.id) } },
                            leading = { Cover(c.api.bookThumbUrl(a.bookId).toString(), Modifier.width(56.dp).clickable { nav.book(a.bookId) }, "About this book") },
                        )
                    }
                    if (more) {
                        item {
                            LaunchedEffect(list.size) { size = list.size + 50 }
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        }
                    }
                }
            }
        }
    }
}
