package com.notebelle.core.common

import java.text.Normalizer

fun normalizeForSearch(input: String): String {
    val trimmed = input.trim().lowercase()
    return Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        .replace("\\p{Mn}+".toRegex(), "")
}
