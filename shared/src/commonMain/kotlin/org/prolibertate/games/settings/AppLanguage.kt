package org.prolibertate.games.settings

import org.prolibertate.games.platform.systemLanguageTag

/**
 * The languages the app is translated into.
 *
 * [nativeName] is the language's name in that language and is never itself
 * translated, so someone who landed on a language they cannot read can still
 * find their own in the picker. [tag] is the stored value (a BCP-47 tag, or
 * "system"), which is language-independent and must not change once shipped.
 */
enum class AppLanguage(val tag: String, val nativeName: String?) {
    /** Follow the phone. Falls back to English for a language we do not ship. */
    SYSTEM("system", null),
    ENGLISH("en", "English"),
    PORTUGUESE("pt", "Português"),
    SPANISH("es", "Español"),
    FRENCH("fr", "Français");

    /**
     * The BCP-47 language this choice selects; [system] is the device's
     * language tag ("pt-BR"), which SYSTEM defers to.
     */
    fun languageTag(system: String = systemLanguageTag()): String = effective(system).tag

    /** The concrete language that will actually be shown. */
    fun effective(system: String = systemLanguageTag()): AppLanguage =
        if (this == SYSTEM) resolveSystem(system) else this

    companion object {
        /** An unknown or missing stored tag is SYSTEM, never a crash. */
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: SYSTEM

        /** The shipped language matching the device's ("pt-BR" is Portuguese), or English. */
        fun resolveSystem(system: String): AppLanguage {
            val language = system.substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it != SYSTEM && it.tag == language } ?: ENGLISH
        }
    }
}
