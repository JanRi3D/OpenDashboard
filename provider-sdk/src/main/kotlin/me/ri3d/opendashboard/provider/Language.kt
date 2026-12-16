package me.ri3d.opendashboard.provider

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import java.util.Locale

/** An app's own texts in the language the launcher speaks. */
object Language {
    /** Null if [language] is not known, or Android is too old to have two languages at once. */
    fun resources(context: Context, language: String?): Resources? {
        if (language == null || Build.VERSION.SDK_INT < 17) return null
        val c = Configuration(context.resources.configuration)
        c.setLocale(Locale(language))
        return context.createConfigurationContext(c).resources
    }
}
