package org.prolibertate.games.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import org.prolibertate.games.settings.AppLanguage
import org.w3c.dom.Element
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory

data class StringKey(val name: String)

data class PluralKey(val name: String)

/** Where [AppText] gets its words. Both Android and Desktop load the bundled XMLs via [XmlStringSource]. */
interface StringSource {
    fun string(key: StringKey, args: Array<out Any>): String
    fun plural(key: PluralKey, quantity: Int, args: Array<out Any>): String
    val locale: Locale
}

/**
 * Pure-JVM/Android string and plural loader reading the shared `i18n/values*` XML files from the
 * classpath. Gives Android, Linux, Windows, and unit tests identical formatting, CLDR plural
 * selection, and instant live locale switching.
 */
class XmlStringSource private constructor(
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
        private val cache = ConcurrentHashMap<AppLanguage, XmlStringSource>()

        fun forLanguage(language: AppLanguage): XmlStringSource {
            val effective = language.effective()
            return cache.getOrPut(effective) { loadFromClasspath(effective) }
        }

        private fun loadFromClasspath(language: AppLanguage): XmlStringSource {
            val dir = if (language == AppLanguage.ENGLISH) "i18n/values" else "i18n/values-${language.tag}"
            val classLoader = XmlStringSource::class.java.classLoader
            val strings = linkedMapOf<String, String>()
            val plurals = linkedMapOf<String, MutableMap<String, String>>()
            for (fileName in STRING_XML_FILES) {
                val path = "$dir/$fileName"
                val stream = classLoader.getResourceAsStream(path)
                    ?: error("Missing i18n resource on classpath: $path")
                stream.use { parseInto(it, strings, plurals) }
            }
            return XmlStringSource(strings, plurals, Locale.forLanguageTag(language.tag))
        }

        fun parseInto(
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

/**
 * Localised text for code that is not a composable: the Katan sentence
 * builders, the catalogue, the updater, the lobby. Composables use
 * [stringResource] and [pluralStringResource]; this exists so plain functions
 * keep their signatures and stay unit-testable.
 */
object AppText {
    @Volatile
    var source: StringSource? = null

    fun install(source: StringSource) {
        this.source = source
    }

    val locale: Locale get() = source?.locale ?: Locale.ENGLISH

    fun get(key: StringKey, vararg args: Any): String =
        (source ?: error("AppText.install has not been called")).string(key, args)

    fun plural(key: PluralKey, quantity: Int, vararg args: Any): String =
        (source ?: error("AppText.install has not been called")).plural(key, quantity, args)
}

val LocalAppStrings = staticCompositionLocalOf<StringSource> {
    AppText.source ?: XmlStringSource.forLanguage(AppLanguage.ENGLISH)
}

@Composable
fun stringResource(key: StringKey): String =
    LocalAppStrings.current.string(key, emptyArray())

@Composable
fun stringResource(key: StringKey, vararg args: Any): String =
    LocalAppStrings.current.string(key, args)

@Composable
fun pluralStringResource(key: PluralKey, count: Int): String =
    LocalAppStrings.current.plural(key, count, emptyArray())

@Composable
fun pluralStringResource(key: PluralKey, count: Int, vararg args: Any): String =
    LocalAppStrings.current.plural(key, count, args)
