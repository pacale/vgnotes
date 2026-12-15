package com.notebelle.core.model

/**
 * Intervallo di auto-riblocco dell'app quando va in background (Blocco 6B).
 */
enum class AppLockTimeout(
    val timeoutMs: Long,
    private val labelIt: String,
    private val labelEn: String,
) {
    IMMEDIATE(0L, "Subito", "Immediately"),
    ONE_MINUTE(60_000L, "1 minuto", "1 minute"),
    FIVE_MINUTES(300_000L, "5 minuti", "5 minutes");

    val label: String get() = l10nText(it = labelIt, en = labelEn)

    companion object {
        fun fromMs(ms: Long): AppLockTimeout = when {
            ms <= 0L -> IMMEDIATE
            ms <= 60_000L -> ONE_MINUTE
            else -> FIVE_MINUTES
        }
    }
}
