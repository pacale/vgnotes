package com.notebelle.core.model

// Livelli creati dall'utente: il pannello mostra i livelli, non i singoli
// oggetti. Gli oggetti appartengono a un livello (layerId); visibilità e
// blocco del livello si sommano ai flag del singolo oggetto.
data class Layer(
    val id: String,
    val name: String,
    val sortOrder: Int = 0,
    val visible: Boolean = true,
    val locked: Boolean = false,
)