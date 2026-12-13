package org.prolibertate.games.i18n

import org.prolibertate.games.settings.AppLanguage
import java.io.File
import java.util.Locale

/**
 * The app's string resources read straight from the shared XMLs, so plain JVM
 * tests can exercise code that goes through [AppText] and check the
 * translations themselves without a device or Robolectric.
 */
class ResourceStrings private constructor(
    private val strings: Map<String, String>,
    private val plurals: Map<String, Map<String, String>>,
    override val locale: Locale,
) : StringSource {

    val stringNames: Set<String> get() = strings.keys
    val pluralNames: Set<String> get() = plurals.keys
    fun raw(name: String): String? = strings[name]
    fun rawPlural(name: String): Map<String, String>? = plurals[name]

    override fun string(key: StringKey, args: Array<out Any>): String {
        val text = strings[key.name] ?: error("no string '${key.name}' for $locale")
        return if (args.isEmpty()) text else String.format(locale, text, *args)
    }

    override fun plural(key: PluralKey, quantity: Int, args: Array<out Any>): String {
        val forms = plurals[key.name] ?: error("no plural '${key.name}' for $locale")
        val text = forms[category(quantity)] ?: forms.getValue("other")
        return if (args.isEmpty()) text else String.format(locale, text, *args)
    }

    /** CLDR "one" for these four languages; French and Portuguese count 0 as one. */
    private fun category(n: Int): String = when (locale.language) {
        "fr", "pt" -> if (n == 0 || n == 1) "one" else "other"
        else -> if (n == 1) "one" else "other"
    }

    companion object {
        /** `shared/src/commonI18n/i18n`, whether Gradle runs from the module or the repo root. */
        val resDir: File = listOf("src/commonI18n/i18n", "shared/src/commonI18n/i18n")
            .map(::File)
            .first { it.isDirectory }

        fun valuesDir(language: AppLanguage): File =
            File(resDir, if (language == AppLanguage.ENGLISH) "values" else "values-${language.tag}")

        fun xmlFiles(language: AppLanguage): List<File> =
            valuesDir(language).listFiles { f -> f.name.startsWith("strings") && f.extension == "xml" }
                .orEmpty().sortedBy { it.name }

        fun load(language: AppLanguage): ResourceStrings {
            val strings = linkedMapOf<String, String>()
            val plurals = linkedMapOf<String, MutableMap<String, String>>()
            for (file in xmlFiles(language)) {
                file.inputStream().use { XmlStringSource.parseInto(it, strings, plurals) }
            }
            return ResourceStrings(strings, plurals, Locale.forLanguageTag(language.tag))
        }
    }
}

/** Installs the strings for [language] into [AppText] for the duration of a test. */
object TestStrings {
    fun install(language: AppLanguage = AppLanguage.ENGLISH) {
        AppText.install(ResourceStrings.load(language))
    }
}
