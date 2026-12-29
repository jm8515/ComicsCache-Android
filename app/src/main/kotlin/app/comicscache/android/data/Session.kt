package app.comicscache.android.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.comicscache.core.theme.DayNight
import app.comicscache.core.theme.ThemeChoice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "comicscache")

/** Who is signed in, to which server. The password is never kept: only the server's session token. */
data class Account(
    val serverUrl: String,
    val username: String,
    val token: String,
    val isAdmin: Boolean,
)

/** How the reader looks and behaves. */
data class ReaderPrefs(
    /** "paged" or "vertical" (long strips and webtoons). */
    val layout: String = "paged",
    /** "screen" fits the whole page, "width" fills the width and scrolls. */
    val fit: String = "screen",
    /** "series" follows the series' reading direction; "ltr" or "rtl" forces one. */
    val direction: String = "series",
    val textScale: Float = 1f,
    val keepScreenOn: Boolean = true,
    /**
     * Tablet mode: two pages side by side when the screen is sideways, and text books turned page by
     * page. "auto" follows the device (on for tablets), "on" or "off" is the reader's own choice.
     */
    val tablet: String = "auto",
    /**
     * How a page turns: "curl" (like paper), "flip" (like a card on its spine) or "slide". "auto" curls,
     * or slides on phones short of memory.
     */
    val turn: String = "auto",
)

class Session(private val context: Context) {
    private object Keys {
        val server = stringPreferencesKey("server")
        val username = stringPreferencesKey("username")
        val token = stringPreferencesKey("token")
        val admin = booleanPreferencesKey("is_admin")
        val theme = stringPreferencesKey("theme")
        val themeDay = stringPreferencesKey("theme_day")
        val themeNight = stringPreferencesKey("theme_night")
        val dayStarts = intPreferencesKey("theme_day_starts")
        val nightStarts = intPreferencesKey("theme_night_starts")
        val lastServer = stringPreferencesKey("last_server")
        val lastUser = stringPreferencesKey("last_user")
        val layout = stringPreferencesKey("reader_layout")
        val fit = stringPreferencesKey("reader_fit")
        val direction = stringPreferencesKey("reader_direction")
        val textScale = floatPreferencesKey("text_scale")
        val keepOn = booleanPreferencesKey("keep_screen_on")
        val tablet = stringPreferencesKey("reader_tablet")
        val turn = stringPreferencesKey("reader_turn")
    }

    val account: Flow<Account?> = context.store.data.map { p ->
        val server = p[Keys.server]
        val token = p[Keys.token]
        if (server.isNullOrBlank() || token.isNullOrBlank()) null
        else Account(server, p[Keys.username].orEmpty(), token, p[Keys.admin] ?: false)
    }

    /** The last server and user name, to fill in the sign-in form after signing out. */
    val lastSignIn: Flow<Pair<String, String>> = context.store.data.map { (it[Keys.lastServer] ?: "") to (it[Keys.lastUser] ?: "") }

    /** A ComiDex theme id picked by hand, or one of [ThemeChoice]'s: by the time of day, or as the phone is set. */
    val theme: Flow<String> = context.store.data.map { it[Keys.theme] ?: ThemeChoice.AUTO }

    /** What [ThemeChoice.AUTO] uses. */
    val dayNight: Flow<DayNight> = context.store.data.map { p ->
        val start = DayNight()
        DayNight(p[Keys.themeDay] ?: start.day, p[Keys.themeNight] ?: start.night, p[Keys.dayStarts] ?: start.dayStarts, p[Keys.nightStarts] ?: start.nightStarts)
    }

    val reader: Flow<ReaderPrefs> = context.store.data.map { p ->
        ReaderPrefs(
            layout = p[Keys.layout] ?: "paged",
            fit = p[Keys.fit] ?: "screen",
            direction = p[Keys.direction] ?: "series",
            textScale = p[Keys.textScale] ?: 1f,
            keepScreenOn = p[Keys.keepOn] ?: true,
            tablet = p[Keys.tablet] ?: "auto",
            turn = p[Keys.turn] ?: "auto",
        )
    }

    suspend fun current(): Account? = account.first()

    suspend fun signedIn(a: Account) {
        context.store.edit {
            it[Keys.server] = a.serverUrl
            it[Keys.username] = a.username
            it[Keys.token] = a.token
            it[Keys.admin] = a.isAdmin
            it[Keys.lastServer] = a.serverUrl
            it[Keys.lastUser] = a.username
        }
    }

    suspend fun updateAdmin(isAdmin: Boolean) {
        context.store.edit { it[Keys.admin] = isAdmin }
    }

    suspend fun signedOut() {
        context.store.edit {
            it.remove(Keys.token)
            it.remove(Keys.server)
            it.remove(Keys.admin)
        }
    }

    suspend fun setTheme(id: String) {
        context.store.edit { it[Keys.theme] = id }
    }

    suspend fun setDayNight(v: DayNight) {
        context.store.edit {
            it[Keys.themeDay] = v.day
            it[Keys.themeNight] = v.night
            it[Keys.dayStarts] = v.dayStarts
            it[Keys.nightStarts] = v.nightStarts
        }
    }

    suspend fun setReader(prefs: ReaderPrefs) {
        context.store.edit {
            it[Keys.layout] = prefs.layout
            it[Keys.fit] = prefs.fit
            it[Keys.direction] = prefs.direction
            it[Keys.textScale] = prefs.textScale
            it[Keys.keepOn] = prefs.keepScreenOn
            it[Keys.tablet] = prefs.tablet
            it[Keys.turn] = prefs.turn
        }
    }
}
