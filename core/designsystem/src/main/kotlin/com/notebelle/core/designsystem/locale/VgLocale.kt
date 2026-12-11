package com.notebelle.core.designsystem.locale

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ITALIAN("it"),
    ENGLISH("en"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage = when (tag?.lowercase(Locale.US)?.substringBefore('-')) {
            "it" -> ITALIAN
            "en" -> ENGLISH
            else -> SYSTEM
        }
    }
}

/**
 * Stato Compose reattivo per cambio lingua istantaneo senza distruggere/ricreare MainActivity.
 */
object VgLocaleState {
    var language: AppLanguage? by mutableStateOf(null)
        internal set
}

val LocalIsItalian = staticCompositionLocalOf {
    Locale.getDefault().language.equals("it", ignoreCase = true)
}

@Composable
fun l10n(it: String, en: String): String = if (LocalIsItalian.current) it else en

fun l10nStatic(it: String, en: String): String =
    if (Locale.getDefault().language.equals("it", ignoreCase = true)) it else en

fun readCurrentAppLanguage(context: Context): AppLanguage {
    val lm = context.getSystemService(LocaleManager::class.java) ?: return AppLanguage.SYSTEM
    val locales = lm.applicationLocales
    if (locales.isEmpty) return AppLanguage.SYSTEM
    return AppLanguage.fromTag(locales[0]?.toLanguageTag())
}

fun resolveEffectiveLocale(context: Context, language: AppLanguage): Locale = when (language) {
    AppLanguage.ITALIAN -> Locale.ITALIAN
    AppLanguage.ENGLISH -> Locale.ENGLISH
    AppLanguage.SYSTEM -> {
        val lm = context.getSystemService(LocaleManager::class.java)
        val sys = lm?.systemLocales
        if (sys != null && !sys.isEmpty) sys[0] ?: Locale.getDefault() else Locale.getDefault()
    }
}

fun syncLocaleState(context: Context): AppLanguage {
    val lang = VgLocaleState.language ?: readCurrentAppLanguage(context).also {
        VgLocaleState.language = it
    }
    Locale.setDefault(resolveEffectiveLocale(context, lang))
    return lang
}

fun applyAppLocale(context: Context, language: AppLanguage) {
    VgLocaleState.language = language
    Locale.setDefault(resolveEffectiveLocale(context, language))
    val lm = context.getSystemService(LocaleManager::class.java) ?: return
    val target = if (language.tag.isEmpty()) {
        LocaleList.getEmptyLocaleList()
    } else {
        LocaleList.forLanguageTags(language.tag)
    }
    if (lm.applicationLocales != target) {
        lm.applicationLocales = target
    }
}

private class LocalizedResourcesContextWrapper(
    base: Context,
    private val overrideResources: Resources,
) : ContextWrapper(base) {
    override fun getResources(): Resources = overrideResources
}

/**
 * Crea un ContextWrapper legato all'Activity (quindi `findActivity()` continua a funzionare)
 * con Resources localizzate istantaneamente, eliminando qualsiasi flicker o ricreazione Activity.
 */
fun createLocalizedContextWrapper(base: Context, language: AppLanguage): Pair<Context, Configuration> {
    val targetLocale = resolveEffectiveLocale(base, language)
    val cfg = Configuration(base.resources.configuration).apply {
        setLocales(LocaleList(targetLocale))
        setLayoutDirection(targetLocale)
    }
    val localizedResources = base.createConfigurationContext(cfg).resources
    return LocalizedResourcesContextWrapper(base, localizedResources) to cfg
}
