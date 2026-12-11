package com.notebelle.core.model

data class Scene(
    val documentId: String,
    val canvasType: CanvasType = CanvasType.INFINITE,
    val pageSetup: PageSetup? = null,
    // Numero di pagine esplicito (pulsante '+'). 0 = deriva dal contenuto.
    // Il rendering usa max(pageCount, pagine dal contenuto + coda bianca).
    val pageCount: Int = 0,
    // Disposizione delle pagine (PAGED): Verticale o Griglia.
    val pageLayoutMode: PageLayoutMode = PageLayoutMode.VERTICAL,
    // Colonne della griglia scelte dall'utente. 0 = adattive a viewport/zoom.
    val gridColumns: Int = 0,
    val objects: List<SceneObject> = emptyList(),
    val lastSeq: Long = 0L,
    val updatedAtMs: Long = 0L,
    val template: Template = Template.BLANK,
    // Colore della carta (bianco/beige/scuro), indipendente dal pattern.
    val paperColor: PaperColor = PaperColor.WHITE,
    val layers: List<Layer> = emptyList(),
)