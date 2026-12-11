package com.notebelle.feature.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Icone classiche e immediatamente riconoscibili per le due modalità di selezione.
// Il set material-icons-core non include né il cursore a freccia né il lazo,
// quindi sono disegnati come vettori dedicati (24dp, tratto pieno/tondo).

/** Freccia cursore classica: punta in alto a sinistra, coda inclinata. */
val CursorArrowIcon: ImageVector = ImageVector.Builder(
    name = "CursorArrow",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    addPath(
        pathData = PathParser().parsePathString(
            "M5.5,2.5 L5.5,19.5 L9.8,15.4 L12.7,21.6 L15.4,20.3 L12.5,14.2 L18.5,13.7 Z",
        ).toNodes(),
        fill = SolidColor(Color.Black),
    )
}.build()

/** Lazo/cappio classico: anello aperto con corda che scende e nodo. */
val LassoIcon: ImageVector = ImageVector.Builder(
    name = "Lasso",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    addPath(
        pathData = PathParser().parsePathString(
            "M12,3.5 C7.3,3.5 3.8,5.9 3.8,9 C3.8,12.1 7.3,14.5 12,14.5 " +
                "C16.7,14.5 20.2,12.1 20.2,9 C20.2,6.9 18.6,5.1 16.1,4.2",
        ).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.9f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
    addPath(
        pathData = PathParser().parsePathString(
            "M12,14.5 C12,16.6 10.8,17.6 9.4,18.6 C8.2,19.5 7.6,20.2 7.8,21.2",
        ).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.9f,
        strokeLineCap = StrokeCap.Round,
    )
    addPath(
        pathData = PathParser().parsePathString(
            "M7.8,21.2 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0",
        ).toNodes(),
        fill = SolidColor(Color.Black),
    )
}.build()
