package com.notebelle.core.model

import java.util.Locale

/**
 * Bilingual text helper usable from any module (no Compose / Android dependency).
 * Returns the Italian string when the effective app locale is Italian, English otherwise.
 * The app keeps [Locale.getDefault] in sync with the in-app language picker.
 */
fun l10nText(it: String, en: String): String =
    if (Locale.getDefault().language.equals("it", ignoreCase = true)) it else en
