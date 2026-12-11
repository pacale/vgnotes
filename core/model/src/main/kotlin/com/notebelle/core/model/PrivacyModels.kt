package com.notebelle.core.model

/**
 * Intervallo di auto-riblocco dell'app quando va in background (Blocco 6B).
 */
enum class AppLockTimeout(val timeoutMs: Long, val label: String) {
    IMMEDIATE(0L, "Subito"),
    ONE_MINUTE(60_000L, "1 minuto"),
    FIVE_MINUTES(300_000L, "5 minuti");

    companion object {
        fun fromMs(ms: Long): AppLockTimeout = when {
            ms <= 0L -> IMMEDIATE
            ms <= 60_000L -> ONE_MINUTE
            else -> FIVE_MINUTES
        }
    }
}
