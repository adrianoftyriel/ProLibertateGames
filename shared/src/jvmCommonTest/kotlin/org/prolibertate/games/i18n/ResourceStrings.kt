package org.prolibertate.games.i18n

import org.prolibertate.games.settings.AppLanguage
import org.w3c.dom.Element
import java.io.File
import java.io.InputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The app's string resources read straight from the shared XMLs, so plain JVM
 * tests can check the translations themselves without a device or
 * Robolectric. Formats with the JVM's own `String.format`, which makes it the
 * reference that [BundledStrings] and [formatText] are checked against.
 */
class ResourceStrings private constructor(
    private val strings: Map<String, String>,
    private val plurals: Map<String, Map<String, String>>,
    override val language: String,
) : StringSource {

    private val locale: Locale = Locale.forLanguageTag(language)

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
                file.inputStream().use { parseInto(it, strings, plurals) }
            }
            return ResourceStrings(strings, plurals, language.tag)
        }

        private fun parseInto(
            stream: InputStream,
            strings: MutableMap<String, String>,
            plurals: MutableMap<String, MutableMap<String, String>>,
        ) {
            val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(stream).documentElement
            val children = root.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i) as? Element ?: continue
                val name = node.getAttribute("name")
                if (name.isBlank()) continue
                when (node.tagName) {
                    "string" -> strings[name] = unescape(node.textContent)
                    "plurals" -> {
                        val items = node.getElementsByTagName("item")
                        plurals[name] = (0 until items.length).associateTo(linkedMapOf()) {
                            val item = items.item(it) as Element
                            item.getAttribute("quantity") to unescape(item.textContent)
                        }
                    }
                }
            }
        }

        /** Android's aapt rules for a string body: outer quotes and backslash escapes. */
        fun unescape(raw: String): String {
            val body = if (raw.length >= 2 && raw.startsWith('"') && raw.endsWith('"')) {
                raw.substring(1, raw.length - 1)
            } else {
                raw
            }
            val out = StringBuilder(body.length)
            var i = 0
            while (i < body.length) {
                val c = body[i]
                if (c == '\\' && i + 1 < body.length) {
                    when (val n = body[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'u' -> {
                            out.append(body.substring(i + 2, i + 6).toInt(16).toChar())
                            i += 4
                        }
                        else -> out.append(n)
                    }
                    i += 2
                } else {
                    out.append(c)
                    i++
                }
            }
            return out.toString()
        }
    }
}

/** Installs the strings the app ships for [language] into [AppText] for the duration of a test. */
object TestStrings {
    fun install(language: AppLanguage = AppLanguage.ENGLISH) {
        AppText.install(BundledStrings.forLanguage(language))
    }
}
