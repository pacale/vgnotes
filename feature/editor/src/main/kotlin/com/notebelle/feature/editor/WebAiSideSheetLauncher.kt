package com.notebelle.feature.editor

import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.notebelle.core.data.ai.AiWebServicePref
import com.notebelle.core.model.l10nText

/**
 * Apre l'app nativa Android ufficiale (ChatGPT / Gemini / Claude / Perplexity) affiancata
 * in Multi-Window Android/HyperOS (`FLAG_ACTIVITY_LAUNCH_ADJACENT`), utile quando un sito web
 * blocca Google Sign-In o Cloudflare dentro la WebView integrata.
 */
internal fun launchNativeAiAppAdjacent(
    context: Context,
    service: AiWebServicePref,
) {
    if (service.packageName.isBlank()) {
        Toast.makeText(
            context,
            l10nText(
                "Nessuna app nativa associata a ${service.label}",
                "No native app associated with ${service.label}",
            ),
            Toast.LENGTH_SHORT,
        ).show()
        return
    }
    val pm = context.packageManager
    val appIntent = pm.getLaunchIntentForPackage(service.packageName)?.apply {
        addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK,
        )
    }
    if (appIntent != null) {
        val launched = runCatching { context.startActivity(appIntent); true }.getOrDefault(false)
        if (launched) return
    }
    Toast.makeText(
        context,
        l10nText(
            "App ${service.label} non installata su questo dispositivo",
            "${service.label} app is not installed on this device",
        ),
        Toast.LENGTH_SHORT,
    ).show()
}

internal fun isNativeAiAppInstalled(context: Context, service: AiWebServicePref): Boolean {
    if (service.packageName.isBlank()) return false
    return runCatching { context.packageManager.getLaunchIntentForPackage(service.packageName) != null }
        .getOrDefault(false)
}
