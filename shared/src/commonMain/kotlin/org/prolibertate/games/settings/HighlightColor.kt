package org.prolibertate.games.settings

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey

/**
 * The colour the app uses to mark what can be played or tapped: legal board
 * squares, selected cards, valid targets.
 *
 * A short list of curated presets rather than a free colour picker, because a
 * highlight has to read against green felt, white cards, parchment and every
 * team chip colour at once. Each preset is bright enough for that, and none is
 * red: red is reserved for removal (see [REMOVE_ARGB]) so a destructive mark is
 * never mistaken for a placement.
 *
 * [tag] is written to DataStore, so it must never change.
 */
enum class HighlightColor(val tag: String, val argb: Long, val label: StringKey) {
    GOLD("gold", 0xFFFFC107, Str.highlight_gold),
    SKY("sky", 0xFF29D3F5, Str.highlight_sky),
    EMERALD("emerald", 0xFF3DDC84, Str.highlight_emerald),
    MAGENTA("magenta", 0xFFFF4FC3, Str.highlight_magenta),
    ORANGE("orange", 0xFFFF8A1F, Str.highlight_orange),
    VIOLET("violet", 0xFFB388FF, Str.highlight_violet),
    ;

    companion object {
        val DEFAULT = GOLD

        /** Argb of the destructive mark, which no preset may use. */
        const val REMOVE_ARGB: Long = 0xFFE53935

        /** Unknown or missing tags fall back to [DEFAULT], so an old or damaged store still loads. */
        fun fromTag(tag: String?): HighlightColor = entries.firstOrNull { it.tag == tag } ?: DEFAULT
    }
}
