package com.notebelle.engine.document

import com.notebelle.core.model.AffineTransform
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.ShapeKind
import com.notebelle.core.model.Template
import com.notebelle.core.model.l10nText
import java.util.UUID

enum class BackgroundKind { RULED, GRID, DOTS, WIDE_RULED, ISOMETRIC, STAFF }

data class BackgroundPattern(val kind: BackgroundKind, val spacing: Float)

// I template di solo sfondo (righe/griglia/punti/foglio largo/isometrica/pentagramma) sono pattern
// procedurali; gli altri generano oggetti reali, modificabili e undoabili.
object TemplateGenerator {

    private const val INK_LIGHT_PAPER = 0xFF444444.toInt()
    private const val TEXT_LIGHT_PAPER = 0xFF222222.toInt()
    private const val INK_DARK_PAPER = 0xFFD8D8E0.toInt()
    private const val TEXT_DARK_PAPER = 0xFFF5F5F7.toInt()

    fun backgroundFor(template: Template): BackgroundPattern? = when (template) {
        Template.RULED -> BackgroundPattern(BackgroundKind.RULED, 40f)
        Template.GRID -> BackgroundPattern(BackgroundKind.GRID, 40f)
        Template.DOTS -> BackgroundPattern(BackgroundKind.DOTS, 40f)
        Template.WIDE_SHEET -> BackgroundPattern(BackgroundKind.WIDE_RULED, 100f)
        Template.ISOMETRIC -> BackgroundPattern(BackgroundKind.ISOMETRIC, 44f)
        Template.STAFF -> BackgroundPattern(BackgroundKind.STAFF, 14f)
        else -> null
    }

    fun objectsFor(template: Template, darkPaper: Boolean = false): List<SceneObject> {
        val ink = if (darkPaper) INK_DARK_PAPER else INK_LIGHT_PAPER
        val text = if (darkPaper) TEXT_DARK_PAPER else TEXT_LIGHT_PAPER
        return when (template) {
            Template.CORNELL -> cornell(ink, text)
            Template.TIMELINE -> timeline(ink, text)
            Template.MINDMAP -> mindmap(ink, text, darkPaper)
            Template.TABLE -> table()
            Template.PLANNER_DAILY -> plannerDaily(text)
            Template.PLANNER_WEEKLY -> plannerWeekly(text)
            Template.PLANNER_MONTHLY -> plannerMonthly(text)
            else -> emptyList()
        }
    }

    private fun cornell(ink: Int, textCol: Int): List<SceneObject> {
        var z = 0
        fun next() = ++z
        return listOf(
            line(220f, 80f, 0f, 820f, next(), ink),
            line(40f, 900f, 720f, 0f, next(), ink),
            text(l10nText(it = "Titolo", en = "Title"), 40f, 20f, 28f, 300f, next(), textCol),
            text(l10nText(it = "Indizi", en = "Cues"), 50f, 90f, 16f, 150f, next(), textCol),
            text(l10nText(it = "Appunti", en = "Notes"), 240f, 90f, 16f, 200f, next(), textCol),
            text(l10nText(it = "Riassunto", en = "Summary"), 50f, 920f, 16f, 200f, next(), textCol),
        )
    }

    private fun timeline(ink: Int, textCol: Int): List<SceneObject> {
        var z = 0
        fun next() = ++z
        val objects = mutableListOf<SceneObject>()
        objects += SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.ShapePayload(ShapeKind.ARROW, 1120f, 0f, ink, 3f),
            transform = AffineTransform.translation(40f, 300f),
            z = next(),
        )
        for (i in 0 until 5) {
            val x = 40f + i * 280f
            objects += line(x, 280f, 0f, 40f, next(), ink)
            objects += text(l10nText(it = "Evento ${i + 1}", en = "Event ${i + 1}"), x - 40f, 340f, 16f, 140f, next(), textCol)
        }
        return objects
    }

    private fun mindmap(ink: Int, textCol: Int, darkPaper: Boolean): List<SceneObject> {
        var z = 0
        fun next() = ++z
        val objects = mutableListOf<SceneObject>()
        val cx = 600f
        val cy = 400f
        val fill = if (darkPaper) 0x22FFFFFF else 0x11444444
        objects += SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.ShapePayload(ShapeKind.ELLIPSE, 240f, 80f, ink, 3f, fill),
            transform = AffineTransform.translation(cx - 120f, cy - 40f),
            z = next(),
        )
        objects += text(l10nText(it = "Idea centrale", en = "Central idea"), cx - 80f, cy - 12f, 18f, 160f, next(), textCol)
        val branches = listOf(
            Pair(200f, 150f), Pair(1000f, 150f), Pair(200f, 650f), Pair(1000f, 650f),
        )
        branches.forEachIndexed { i, (bx, by) ->
            objects += SceneObject(
                id = UUID.randomUUID().toString(),
                payload = ObjectPayload.ShapePayload(ShapeKind.LINE, bx - cx, by - cy, ink, 2f),
                transform = AffineTransform.translation(cx, cy),
                z = next(),
            )
            objects += SceneObject(
                id = UUID.randomUUID().toString(),
                payload = ObjectPayload.ShapePayload(ShapeKind.ELLIPSE, 180f, 60f, ink, 2f),
                transform = AffineTransform.translation(bx - 90f, by - 30f),
                z = next(),
            )
            objects += text(l10nText(it = "Ramo ${i + 1}", en = "Branch ${i + 1}"), bx - 60f, by - 10f, 16f, 120f, next(), textCol)
        }
        return objects
    }

    private fun table(): List<SceneObject> = listOf(
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TablePayload(
                rows = 5,
                cols = 4,
                cellWidth = 180f,
                cellHeight = 48f,
                cells = listOf(
                    l10nText(it = "Colonna 1", en = "Column 1"),
                    l10nText(it = "Colonna 2", en = "Column 2"),
                    l10nText(it = "Colonna 3", en = "Column 3"),
                    l10nText(it = "Colonna 4", en = "Column 4"),
                ),
            ),
            transform = AffineTransform.translation(40f, 80f),
            z = 1,
        ),
    )

    private fun plannerDaily(textCol: Int): List<SceneObject> = listOf(
        text(l10nText(it = "Planner giornaliero — Data: ___ / ___", en = "Daily planner — Date: ___ / ___"), 40f, 32f, 22f, 460f, 1, textCol),
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TablePayload(
                rows = 11,
                cols = 2,
                cellWidth = 220f,
                cellHeight = 44f,
                cells = listOf(
                    l10nText(it = "Orario", en = "Time"), l10nText(it = "Attività / Lezioni", en = "Tasks / Classes"),
                    "08:00", "", "09:00", "", "10:00", "", "11:00", "", "12:00", "",
                    "14:00", "", "15:00", "", "16:00", "", "17:00", "", "18:00", "",
                ),
            ),
            transform = AffineTransform.translation(40f, 80f),
            z = 2,
        ),
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TablePayload(
                rows = 5,
                cols = 1,
                cellWidth = 240f,
                cellHeight = 48f,
                cells = listOf(
                    l10nText(it = "Priorità di oggi", en = "Today's priorities"),
                    "1.",
                    "2.",
                    "3.",
                    l10nText(it = "Note rapide", en = "Quick notes"),
                ),
            ),
            transform = AffineTransform.translation(500f, 80f),
            z = 3,
        ),
    )

    private fun plannerWeekly(textCol: Int): List<SceneObject> = listOf(
        text(l10nText(it = "Planner settimanale", en = "Weekly planner"), 40f, 32f, 22f, 360f, 1, textCol),
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TablePayload(
                rows = 5,
                cols = 7,
                cellWidth = 104f,
                cellHeight = 64f,
                cells = listOf(
                    l10nText(it = "Lun", en = "Mon"),
                    l10nText(it = "Mar", en = "Tue"),
                    l10nText(it = "Mer", en = "Wed"),
                    l10nText(it = "Gio", en = "Thu"),
                    l10nText(it = "Ven", en = "Fri"),
                    l10nText(it = "Sab", en = "Sat"),
                    l10nText(it = "Dom", en = "Sun"),
                ),
            ),
            transform = AffineTransform.translation(40f, 80f),
            z = 2,
        ),
    )

    private fun plannerMonthly(textCol: Int): List<SceneObject> = listOf(
        text(l10nText(it = "Planner mensile — Mese: ______________", en = "Monthly planner — Month: ______________"), 40f, 32f, 22f, 480f, 1, textCol),
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TablePayload(
                rows = 6,
                cols = 7,
                cellWidth = 104f,
                cellHeight = 68f,
                cells = listOf(
                    l10nText(it = "Lun", en = "Mon"),
                    l10nText(it = "Mar", en = "Tue"),
                    l10nText(it = "Mer", en = "Wed"),
                    l10nText(it = "Gio", en = "Thu"),
                    l10nText(it = "Ven", en = "Fri"),
                    l10nText(it = "Sab", en = "Sat"),
                    l10nText(it = "Dom", en = "Sun"),
                ),
            ),
            transform = AffineTransform.translation(40f, 80f),
            z = 2,
        ),
    )

    private fun line(x: Float, y: Float, dx: Float, dy: Float, z: Int, ink: Int = INK_LIGHT_PAPER): SceneObject =
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.ShapePayload(ShapeKind.LINE, dx, dy, ink, 2f),
            transform = AffineTransform.translation(x, y),
            z = z,
        )

    private fun text(
        value: String,
        x: Float,
        y: Float,
        fontSize: Float,
        width: Float,
        z: Int,
        textCol: Int = TEXT_LIGHT_PAPER,
    ): SceneObject =
        SceneObject(
            id = UUID.randomUUID().toString(),
            payload = ObjectPayload.TextPayload(value, fontSize, textCol, width, fontSize * 1.4f),
            transform = AffineTransform.translation(x, y),
            z = z,
        )
}