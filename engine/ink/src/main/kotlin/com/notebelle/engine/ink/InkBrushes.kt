@file:SuppressLint("RestrictedApi")

package com.notebelle.engine.ink

import android.annotation.SuppressLint
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.StockBrushes
import com.notebelle.core.model.BrushSpec
import com.notebelle.core.model.BrushType

object InkBrushes {

    // Singleton di famiglia: StockBrushes può restituire istanze nuove a ogni
    // chiamata e BrushFamily non garantisce equals strutturale. Confrontando
    // istanze sempre diverse, typeOf() ricadeva su PEN: l'evidenziatore perdeva
    // opacità/multiply e diventava una linea piena da penna dopo il commit.
    private val PEN_FAMILY = StockBrushes.pressurePen()
    private val PENCIL_FAMILY = StockBrushes.pencilUnstable
    private val HIGHLIGHTER_FAMILY = StockBrushes.highlighter(SelfOverlap.DISCARD)
    private val ERASER_FAMILY = StockBrushes.marker()

    fun familyFor(type: BrushType): BrushFamily = when (type) {
        BrushType.PEN -> PEN_FAMILY
        BrushType.PENCIL -> PENCIL_FAMILY
        BrushType.HIGHLIGHTER -> HIGHLIGHTER_FAMILY
        BrushType.ERASER -> ERASER_FAMILY
    }

    fun typeOf(family: BrushFamily): BrushType = when (family) {
        HIGHLIGHTER_FAMILY -> BrushType.HIGHLIGHTER
        PENCIL_FAMILY -> BrushType.PENCIL
        PEN_FAMILY -> BrushType.PEN
        ERASER_FAMILY -> BrushType.ERASER
        else -> BrushType.PEN
    }

    // L'epsilon non è persistita: derivarla dalla size la rende riproducibile
    // identica tra authoring e ricostruzione da disco.
    fun toInk(spec: BrushSpec): Brush {
        // Opacità per strumento (evidenziatore traslucido di default). L'alpha
        // del colore viene sostituita dall'opacità dello strumento.
        val alpha = (spec.opacity * 255).toInt().coerceIn(0, 255)
        val color = (spec.colorArgb and 0x00FFFFFF) or (alpha shl 24)
        // Nessuna moltiplicazione della size: la larghezza è il brushSize scelto.
        // Un moltiplicatore qui si componeva a ogni round-trip (toStrokeData
        // salva la size fisica), facendo lievitare il tratto a ogni caricamento.
        return Brush.createWithColorIntArgb(
            familyFor(spec.type),
            color,
            spec.size,
            spec.size / 30f,
        )
    }
}
