package org.prolibertate.games.i18n

import org.prolibertate.games.R
import org.prolibertate.games.settings.AppLanguage
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The app's string resources read straight from the XML, so plain JVM tests can
 * exercise code that goes through [AppText] and check the translations
 * themselves, without a device or Robolectric.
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

    override fun string(id: Int, args: Array<out Any>): String {
        val name = stringNames(id)
        val text = strings[name] ?: error("no string '$name' for $locale")
        return String.format(locale, text, *args)
    }

    override fun plural(id: Int, quantity: Int, args: Array<out Any>): String {
        val name = pluralNames(id)
        val forms = plurals[name] ?: error("no plural '$name' for $locale")
        val text = forms[category(quantity)] ?: forms.getValue("other")
        return String.format(locale, text, *args)
    }

    /** CLDR "one" for these four languages; French and Portuguese count 0 as one. */
    private fun category(n: Int): String = when (locale.language) {
        "fr", "pt" -> if (n == 0 || n == 1) "one" else "other"
        else -> if (n == 1) "one" else "other"
    }

    companion object {
        private val stringIds: Map<Int, String> by lazy {
            R.string::class.java.fields.associate { it.getInt(null) to it.name }
        }
        private val pluralIds: Map<Int, String> by lazy {
            // R.plurals only exists once a plural has been declared.
            runCatching { Class.forName(R::class.java.name + "\$plurals") }.getOrNull()
                ?.fields.orEmpty().associate { it.getInt(null) to it.name }
        }

        private fun stringNames(id: Int) = stringIds[id] ?: error("unknown string id $id")
        private fun pluralNames(id: Int) = pluralIds[id] ?: error("unknown plural id $id")

        /** `app/src/main/res`, whether Gradle runs from the module or the repo root. */
        val resDir: File = listOf("src/main/res", "app/src/main/res").map(::File).first { it.isDirectory }

        fun valuesDir(language: AppLanguage): File =
            File(resDir, if (language == AppLanguage.ENGLISH) "values" else "values-${language.tag}")

        fun xmlFiles(language: AppLanguage): List<File> =
            valuesDir(language).listFiles { f -> f.name.startsWith("strings") && f.extension == "xml" }
                .orEmpty().sortedBy { it.name }

        fun load(language: AppLanguage): ResourceStrings {
            val strings = linkedMapOf<String, String>()
            val plurals = linkedMapOf<String, Map<String, String>>()
            for (file in xmlFiles(language)) {
                val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(file).documentElement
                val children = root.childNodes
                for (i in 0 until children.length) {
                    val node = children.item(i) as? Element ?: continue
                    val name = node.getAttribute("name")
                    when (node.tagName) {
                        "string" -> strings[name] = unescape(node.textContent)
                        "plurals" -> {
                            val items = node.getElementsByTagName("item")
                            plurals[name] = (0 until items.length).associate {
                                val item = items.item(it) as Element
                                item.getAttribute("quantity") to unescape(item.textContent)
                            }
                        }
                    }
                }
            }
            return ResourceStrings(strings, plurals, Locale.forLanguageTag(language.tag))
        }

        /** Android's aapt rules for a string body: backslash escapes. */
        fun unescape(raw: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c == '\\' && i + 1 < raw.length) {
                    when (val n = raw[i + 1]) {
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'u' -> {
                            out.append(raw.substring(i + 2, i + 6).toInt(16).toChar())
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

/** Installs the English strings into [AppText] for the duration of a test class. */
object TestStrings {
    fun install(language: AppLanguage = AppLanguage.ENGLISH) {
        AppText.install(ResourceStrings.load(language))
    }
}
