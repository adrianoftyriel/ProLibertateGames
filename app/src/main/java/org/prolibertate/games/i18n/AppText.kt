package org.prolibertate.games.i18n

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import org.prolibertate.games.settings.AppLanguage
import java.util.Locale

/** Where [AppText] gets its words. The Android one reads resources; tests read the XML. */
interface StringSource {
    fun string(@StringRes id: Int, args: Array<out Any>): String
    fun plural(@PluralsRes id: Int, quantity: Int, args: Array<out Any>): String
    val locale: Locale
}

class ResourcesStringSource(
    private val resources: Resources,
    override val locale: Locale,
) : StringSource {
    override fun string(id: Int, args: Array<out Any>): String =
        if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args)

    override fun plural(id: Int, quantity: Int, args: Array<out Any>): String =
        resources.getQuantityString(id, quantity, *args)
}

/**
 * Localised text for code that is not a composable: the Katan sentence
 * builders, the catalogue, the updater, the lobby. Composables should still use
 * `stringResource`; this exists so those plain functions keep their signatures
 * and stay unit-testable.
 *
 * It holds whatever [install] was last given. The UI installs the selected
 * language before it composes anything, and re-installs when the language
 * changes, so every call reads the current language.
 */
object AppText {
    @Volatile
    var source: StringSource? = null

    fun install(source: StringSource) {
        this.source = source
    }

    val locale: Locale get() = source?.locale ?: Locale.ENGLISH

    fun get(@StringRes id: Int, vararg args: Any): String =
        (source ?: error("AppText.install has not been called")).string(id, args)

    fun plural(@PluralsRes id: Int, quantity: Int, vararg args: Any): String =
        (source ?: error("AppText.install has not been called")).plural(id, quantity, args)
}

/** A context whose resources are in [language], whatever the phone is set to. */
fun Context.localizedFor(language: AppLanguage): Context {
    val locale = language.locale()
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return createConfigurationContext(config)
}
