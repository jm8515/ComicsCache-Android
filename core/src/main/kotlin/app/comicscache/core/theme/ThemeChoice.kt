package app.comicscache.core.theme

/**
 * What the app shows when it goes by the time of day: [day] in daylight, [night] in the evening and overnight.
 * [dayStarts] and [nightStarts] are hours (0 to 23) on the device's own clock. The desktop and web apps start with
 * the same values.
 */
data class DayNight(
    val day: String = "light",
    val night: String = "dark",
    val dayStarts: Int = 7,
    val nightStarts: Int = 19,
) {
    /** The day may run past midnight (20 to 6), and is the whole day when both ends are the same hour. */
    fun isDaytime(hour: Int): Boolean =
        if (dayStarts < nightStarts) hour in dayStarts until nightStarts else hour >= dayStarts || hour < nightStarts

    fun themeAt(hour: Int): String = if (isDaytime(hour)) day else night
}

/** The saved theme choice: one of these two, or the id of a theme picked by hand, which stays. */
object ThemeChoice {
    /** Light by day and dark in the evening and overnight. What a phone starts with. */
    const val AUTO = "auto"

    /** Light or Noir, as the phone's own light or dark setting says. */
    const val SYSTEM = "system"

    /** The id of the theme to show now. */
    fun themeId(choice: String, dayNight: DayNight, hour: Int, systemDark: Boolean): String {
        val id = when (choice) {
            AUTO -> dayNight.themeAt(hour)
            SYSTEM -> if (systemDark) "dark" else "light"
            else -> choice
        }
        return ComiDexTokens.RENAMED[id] ?: id
    }
}
