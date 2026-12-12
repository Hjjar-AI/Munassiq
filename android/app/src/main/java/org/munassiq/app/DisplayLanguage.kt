package org.munassiq.app

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

internal const val DEFAULT_DISPLAY_LANGUAGE = "ar"

internal fun displayLanguage(choice: String?): String = when (choice) {
    "en" -> "en"
    "system" -> if (Resources.getSystem().configuration.locales[0].language == "en") "en" else DEFAULT_DISPLAY_LANGUAGE
    else -> DEFAULT_DISPLAY_LANGUAGE
}

internal fun Context.displayLanguage(): String =
    displayLanguage(getSharedPreferences("display", Context.MODE_PRIVATE).getString("language", null))

internal fun Context.withDisplayLanguage(): Context {
    val locale = Locale.forLanguageTag(displayLanguage())
    val configuration = Configuration(resources.configuration).apply { setLocale(locale) }
    return createConfigurationContext(configuration)
}
