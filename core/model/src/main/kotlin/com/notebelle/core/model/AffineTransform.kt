package com.notebelle.core.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class AffineTransform(
    val a: Float = 1f,
    val b: Float = 0f,
    val c: Float = 0f,
    val d: Float = 1f,
    val tx: Float = 0f,
    val ty: Float = 0f,
) {
    fun applyX(x: Float, y: Float): Float = a * x + c * y + tx

    fun applyY(x: Float, y: Float): Float = b * x + d * y + ty

    operator fun times(other: AffineTransform): AffineTransform = AffineTransform(
        a = a * other.a + c * other.b,
        b = b * other.a + d * other.b,
        c = a * other.c + c * other.d,
        d = b * other.c + d * other.d,
        tx = a * other.tx + c * other.ty + tx,
        ty = b * other.tx + d * other.ty + ty,
    )

    fun determinant(): Float = a * d - b * c

    fun inverse(): AffineTransform? {
        val det = determinant()
        if (abs(det) < 1e-12f) return null
        val ia = d / det
        val ib = -b / det
        val ic = -c / det
        val id = a / det
        return AffineTransform(
            a = ia,
            b = ib,
            c = ic,
            d = id,
            tx = -(ia * tx + ic * ty),
            ty = -(ib * tx + id * ty),
        )
    }

    fun applyToBounds(bounds: Bounds): Bounds {
        val xs = floatArrayOf(
            applyX(bounds.minX, bounds.minY),
            applyX(bounds.maxX, bounds.minY),
            applyX(bounds.minX, bounds.maxY),
            applyX(bounds.maxX, bounds.maxY),
        )
        val ys = floatArrayOf(
            applyY(bounds.minX, bounds.minY),
            applyY(bounds.maxX, bounds.minY),
            applyY(bounds.minX, bounds.maxY),
            applyY(bounds.maxX, bounds.maxY),
        )
        return Bounds(xs.min(), ys.min(), xs.max(), ys.max())
    }

    companion object {
        val IDENTITY = AffineTransform()

        fun translation(tx: Float, ty: Float): AffineTransform = AffineTransform(tx = tx, ty = ty)

        fun scale(sx: Float, sy: Float): AffineTransform = AffineTransform(a = sx, d = sy)

        fun rotation(radians: Float): AffineTransform = AffineTransform(
            a = cos(radians),
            b = sin(radians),
            c = -sin(radians),
            d = cos(radians),
        )
    }
}