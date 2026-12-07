package org.prolibertate.games.i18n

import org.junit.rules.ExternalResource
import org.prolibertate.games.settings.AppLanguage

/**
 * `@get:Rule val strings = EnglishStringsRule()` in any test that reaches code
 * which reads [AppText]. Restores whatever was installed afterwards.
 */
class EnglishStringsRule(private val language: AppLanguage = AppLanguage.ENGLISH) : ExternalResource() {
    private var previous: StringSource? = null

    override fun before() {
        previous = AppText.source
        TestStrings.install(language)
    }

    override fun after() {
        AppText.source = previous
    }
}
