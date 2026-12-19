package org.prolibertate.games.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import org.prolibertate.games.settings.AppLanguage
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock
import kotlin.concurrent.Volatile

data class StringKey(val name: String)

data class PluralKey(val name: String)

/** Where [AppText] gets its words. Every platform reads the compiled-in tables via [BundledStrings]. */
interface StringSource {
    fun string(key: StringKey, args: Array<out Any>): String
    fun plural(key: PluralKey, quantity: Int, args: Array<out Any>): String

    /** The BCP-47 tag of the text, which decides plural rules and the decimal separator. */
    val language: String
}

/** CLDR "one" for the four shipped languages; French and Portuguese count 0 as one. */
internal fun pluralCategory(language: String, n: Int): String = when (language.substringBefore('-')) {
    "fr", "pt" -> if (n == 0 || n == 1) "one" else "other"
    else -> if (n == 1) "one" else "other"
}

/**
 * The shared `i18n/values*` XML files, compiled into Kotlin tables by the
 * `generatePlgStrings` build task. Gives Android, iOS, Linux, Windows and the
 * unit tests identical text, formatting, plural selection and instant live
 * language switching, with nothing parsed at run time.
 */
class BundledStrings private constructor(
    private val strings: Map<String, String>,
    private val plurals: Map<String, Map<String, String>>,
    override val language: String,
) : StringSource {

    val stringNames: Set<String> get() = strings.keys
    val pluralNames: Set<String> get() = plurals.keys
    fun raw(name: String): String? = strings[name]
    fun rawPlural(name: String): Map<String, String>? = plurals[name]

    override fun string(key: StringKey, args: Array<out Any>): String {
        val text = strings[key.name] ?: error("no string '${key.name}' for $language")
        return if (args.isEmpty()) text else formatText(text, args, language)
    }

    override fun plural(key: PluralKey, quantity: Int, args: Array<out Any>): String {
        val forms = plurals[key.name] ?: error("no plural '${key.name}' for $language")
        val text = forms[pluralCategory(language, quantity)] ?: forms.getValue("other")
        return if (args.isEmpty()) text else formatText(text, args, language)
    }

    companion object {
        private val lock = PlatformLock()
        private val cache = HashMap<AppLanguage, BundledStrings>()

        fun forLanguage(language: AppLanguage): BundledStrings {
            val effective = language.effective()
            return lock.withLock {
                cache.getOrPut(effective) {
                    BundledStrings(
                        StringTables.strings(effective.tag),
                        StringTables.plurals(effective.tag),
                        effective.tag,
                    )
                }
            }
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

    /** The BCP-47 tag of the installed language, English until one is installed. */
    val language: String get() = source?.language ?: "en"

    fun get(key: StringKey, vararg args: Any): String =
        (source ?: error("AppText.install has not been called")).string(key, args)

    fun plural(key: PluralKey, quantity: Int, vararg args: Any): String =
        (source ?: error("AppText.install has not been called")).plural(key, quantity, args)
}

val LocalAppStrings = staticCompositionLocalOf<StringSource> {
    AppText.source ?: BundledStrings.forLanguage(AppLanguage.ENGLISH)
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
