package com.notebelle.app

import android.graphics.PointF
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.platform.app.InstrumentationRegistry

object StylusInput {

    fun injectStroke(
        points: List<PointF>,
        toolType: Int = MotionEvent.TOOL_TYPE_STYLUS,
        buttonState: Int = 0,
    ) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        for (i in points.indices) {
            val action = when (i) {
                0 -> MotionEvent.ACTION_DOWN
                points.lastIndex -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = singlePointerEvent(downTime, action, points[i], toolType, buttonState)
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(10)
        }
    }

    // WP4: hover dello stylus (nessun contatto) per il cursore hover.
    fun injectHover(
        points: List<PointF>,
        exit: Boolean = true,
        buttonState: Int = 0,
        toolType: Int = MotionEvent.TOOL_TYPE_STYLUS,
        pressure: Float? = null,
    ) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        for (i in points.indices) {
            val action = when (i) {
                0 -> MotionEvent.ACTION_HOVER_ENTER
                points.lastIndex -> if (exit) MotionEvent.ACTION_HOVER_EXIT else MotionEvent.ACTION_HOVER_MOVE
                else -> MotionEvent.ACTION_HOVER_MOVE
            }
            val event = singlePointerEvent(downTime, action, points[i], toolType, buttonState, pressure)
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(10)
        }
    }

    // Pennino giù + movimento, poi pausa a penna ancora premuta (serve per
    // fotografare le anteprime live e per il monitor di quiete hold-to-shape),
    // callback opzionale durante la pausa, infine rilascio sull'ultimo punto.
    fun injectStrokeWithHold(
        points: List<PointF>,
        holdMs: Long,
        toolType: Int = MotionEvent.TOOL_TYPE_STYLUS,
        duringHold: (() -> Unit)? = null,
        jitterAfterHold: List<PointF> = emptyList(),
    ) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()
        for (i in points.indices) {
            val action = if (i == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_MOVE
            val event = singlePointerEvent(downTime, action, points[i], toolType)
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(16)
        }
        SystemClock.sleep(holdMs)
        duringHold?.invoke()
        // Micro-movimenti della punta dopo lo snap: è il caso che faceva
        // collassare le forme chiuse (estremo trascinato sulla punta).
        for (p in jitterAfterHold) {
            val event = singlePointerEvent(downTime, MotionEvent.ACTION_MOVE, p, toolType)
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(16)
        }
        val up = singlePointerEvent(downTime, MotionEvent.ACTION_UP, points.last(), toolType)
        automation.injectInputEvent(up, true)
        up.recycle()
    }

    // Pennino che traccia, poi un secondo dito interrompe la gesture (cancel):
    // serve a verificare che le anteprime temporanee (lazo) vengano distrutte.
    fun injectStrokeThenSecondFinger(points: List<PointF>, finger: PointF) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()

        fun send(event: MotionEvent) {
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(16)
        }

        send(singlePointerEvent(downTime, MotionEvent.ACTION_DOWN, points.first(), MotionEvent.TOOL_TYPE_STYLUS))
        for (i in 1 until points.size) {
            send(singlePointerEvent(downTime, MotionEvent.ACTION_MOVE, points[i], MotionEvent.TOOL_TYPE_STYLUS))
        }
        val moved = PointF(finger.x + 20f, finger.y + 20f)
        send(
            twoPointerEvent(
                downTime,
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                points.last(), finger,
            ),
        )
        send(twoPointerEvent(downTime, MotionEvent.ACTION_MOVE, points.last(), moved))
        send(
            twoPointerEvent(
                downTime,
                MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                points.last(), moved,
            ),
        )
        send(singlePointerEvent(downTime, MotionEvent.ACTION_UP, points.last(), MotionEvent.TOOL_TYPE_STYLUS))
    }

    // Pennino giù + palmo (dito) che si muove + pennino che scrive e si solleva.
    fun injectStylusWithPalm(stylusPoints: List<PointF>, palmCenter: PointF) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()

        fun send(event: MotionEvent) {
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(10)
        }

        send(singlePointerEvent(downTime, MotionEvent.ACTION_DOWN, stylusPoints.first(), MotionEvent.TOOL_TYPE_STYLUS))

        val fingerDown = PointF(palmCenter.x, palmCenter.y)
        send(
            twoPointerEvent(
                downTime,
                MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                stylusPoints.first(),
                fingerDown,
            ),
        )
        for (step in 1..3) {
            send(
                twoPointerEvent(
                    downTime,
                    MotionEvent.ACTION_MOVE,
                    stylusPoints.first(),
                    PointF(palmCenter.x + step * 30f, palmCenter.y + step * 10f),
                ),
            )
        }
        send(
            twoPointerEvent(
                downTime,
                MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                stylusPoints.first(),
                PointF(palmCenter.x + 90f, palmCenter.y + 30f),
            ),
        )
        for (i in 1 until stylusPoints.size) {
            val action = if (i == stylusPoints.lastIndex) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE
            send(singlePointerEvent(downTime, action, stylusPoints[i], MotionEvent.TOOL_TYPE_STYLUS))
        }
    }

    // Pinch a due dita: allontana i pointer dal centro (zoom-in).
    fun injectPinch(center: PointF, startDistance: Float, endDistance: Float, steps: Int = 8) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val downTime = SystemClock.uptimeMillis()

        fun send(event: MotionEvent) {
            automation.injectInputEvent(event, true)
            event.recycle()
            SystemClock.sleep(16)
        }

        fun fingerCoords(distance: Float): Array<MotionEvent.PointerCoords> {
            val half = distance / 2f
            return arrayOf(
                MotionEvent.PointerCoords().apply { x = center.x - half; y = center.y; pressure = 1f; size = 1f },
                MotionEvent.PointerCoords().apply { x = center.x + half; y = center.y; pressure = 1f; size = 1f },
            )
        }

        val properties = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER },
            MotionEvent.PointerProperties().apply { id = 1; toolType = MotionEvent.TOOL_TYPE_FINGER },
        )

        fun event(action: Int, distance: Float, pointerCount: Int): MotionEvent = MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action, pointerCount, properties,
            fingerCoords(distance), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )

        send(event(MotionEvent.ACTION_DOWN, startDistance, 1))
        send(event(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), startDistance, 2))
        for (step in 1..steps) {
            val distance = startDistance + (endDistance - startDistance) * step / steps
            send(event(MotionEvent.ACTION_MOVE, distance, 2))
        }
        send(event(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), endDistance, 2))
        send(event(MotionEvent.ACTION_UP, endDistance, 1))
    }

    private fun singlePointerEvent(
        downTime: Long,
        action: Int,
        point: PointF,
        toolType: Int,
        buttonState: Int = 0,
        pressureOverride: Float? = null,
    ): MotionEvent {
        val properties = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                this.toolType = toolType
            },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = point.x
                y = point.y
                pressure = pressureOverride ?: if (toolType == MotionEvent.TOOL_TYPE_STYLUS) 0.6f else 1f
                size = 1f
            },
        )
        val source = if (toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER) {
            InputDevice.SOURCE_STYLUS
        } else {
            InputDevice.SOURCE_TOUCHSCREEN
        }
        return MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action, 1, properties, coords,
            0, buttonState, 1f, 1f, 0, 0, source, 0,
        )
    }

    private fun twoPointerEvent(
        downTime: Long,
        action: Int,
        stylus: PointF,
        finger: PointF,
    ): MotionEvent {
        val properties = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_STYLUS
            },
            MotionEvent.PointerProperties().apply {
                id = 1
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = stylus.x
                y = stylus.y
                pressure = 0.6f
                size = 1f
            },
            MotionEvent.PointerCoords().apply {
                x = finger.x
                y = finger.y
                pressure = 1f
                size = 1f
            },
        )
        return MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action, 2, properties, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0,
        )
    }
}
