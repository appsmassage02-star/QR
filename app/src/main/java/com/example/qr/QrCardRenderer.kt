package com.example.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.NotesPosition
import com.example.utils.InputValidator
import kotlin.math.roundToInt

/**
 * Single source of truth for rendering the final QR card across:
 * 1) In-app preview
 * 2) Gallery PNG (MediaStore)
 * 3) SAF PNG
 * 4) Shared PNG (FileProvider / Sharesheet)
 * 5) Android Print Framework (PDF page)
 *
 * Strictly displays ONLY the QR code and (optionally) the user's note in the chosen
 * position (ABOVE_QR / BELOW_QR). No personal contact fields are ever drawn outside the QR.
 */
object QrCardRenderer {

    private const val NOTE_INK_COLOR = 0xFF13201D.toInt()
    private const val MIN_TEXT_SIZE_RATIO = 0.018f
    private const val DEFAULT_TEXT_SIZE_RATIO = 0.036f

    data class CardLayoutSpec(
        val width: Int,
        val height: Int,
        val qrRect: Rect,
        val noteRect: Rect?,
        val normalizedNote: String,
        val notesPosition: NotesPosition,
        val staticLayout: StaticLayout?
    )

    fun loadNoteTypeface(context: Context): Typeface? {
        return try {
            ResourcesCompat.getFont(context, R.font.cairo)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Generates a unified bitmap used identically for in-app preview, PNG export, and sharing.
     */
    fun renderCardBitmap(
        context: Context,
        vCardContent: String,
        notes: String,
        notesPosition: NotesPosition,
        targetWidthPx: Int = 1200,
        qrSourceSizePx: Int = 1024
    ): Bitmap {
        val typeface = loadNoteTypeface(context)
        val normalizedNote = InputValidator.normalizeNotes(notes)
        val dynamicHeightPx = computePreferredBitmapHeight(
            targetWidthPx = targetWidthPx,
            normalizedNote = normalizedNote,
            typeface = typeface
        )
        val spec = computeCardLayout(
            targetWidth = targetWidthPx,
            targetHeight = dynamicHeightPx,
            notes = normalizedNote,
            notesPosition = notesPosition,
            typeface = typeface
        )
        val qrRenderSize = maxOf(qrSourceSizePx, spec.qrRect.width())
        val qrBitmap = QrCodeGenerator.generateBitmap(
            content = vCardContent,
            sizePx = qrRenderSize
        )
        return try {
            val output = Bitmap.createBitmap(targetWidthPx, dynamicHeightPx, Bitmap.Config.ARGB_8888)
            val canvasPixels = IntArray(targetWidthPx * dynamicHeightPx) { Color.WHITE }

            // Copy QR modules directly into spec.qrRect using nearest-neighbor sampling
            // to guarantee pure #000000/#FFFFFF contrast without anti-aliasing blur.
            val dst = spec.qrRect
            val srcW = qrBitmap.width
            val srcH = qrBitmap.height
            val srcPixels = IntArray(srcW * srcH)
            qrBitmap.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)

            val dstW = dst.width().coerceAtLeast(1)
            val dstH = dst.height().coerceAtLeast(1)
            for (dy in 0 until dstH) {
                val py = dst.top + dy
                if (py !in 0 until dynamicHeightPx) continue
                val sy = (dy * srcH) / dstH
                val srcRowOffset = sy * srcW
                val dstRowOffset = py * targetWidthPx
                for (dx in 0 until dstW) {
                    val px = dst.left + dx
                    if (px !in 0 until targetWidthPx) continue
                    val sx = (dx * srcW) / dstW
                    canvasPixels[dstRowOffset + px] = srcPixels[srcRowOffset + sx]
                }
            }
            output.setPixels(canvasPixels, 0, targetWidthPx, 0, 0, targetWidthPx, dynamicHeightPx)

            // Draw optional note via Android StaticLayout on Canvas (never touching qrRect).
            val layout = spec.staticLayout
            val noteBounds = spec.noteRect
            if (layout != null && noteBounds != null) {
                val canvas = Canvas(output)
                canvas.save()
                val textX = ((spec.width - layout.width) / 2f)
                canvas.translate(textX, noteBounds.top.toFloat())
                layout.draw(canvas)
                canvas.restore()
            }
            output
        } finally {
            if (!qrBitmap.isRecycled) {
                qrBitmap.recycle()
            }
        }
    }

    /**
     * Draws the final card onto any Canvas of known dimensions (Bitmap or Print PdfDocument page).
     */
    fun drawCardOnCanvas(
        canvas: Canvas,
        targetWidth: Int,
        targetHeight: Int,
        qrBitmap: Bitmap,
        notes: String,
        notesPosition: NotesPosition,
        typeface: Typeface? = null
    ): CardLayoutSpec {
        val spec = computeCardLayout(
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            notes = notes,
            notesPosition = notesPosition,
            typeface = typeface
        )

        // 1. Pure white print-friendly background
        val backgroundPaint = Paint().apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, spec.width.toFloat(), spec.height.toFloat(), backgroundPaint)

        // 2. Draw crisp QR modules without anti-aliasing blur
        val qrPaint = Paint().apply {
            isFilterBitmap = false
            isAntiAlias = false
            isDither = false
        }
        canvas.drawBitmap(qrBitmap, null, spec.qrRect, qrPaint)

        // 3. Draw optional note strictly outside QR without clipping or overlap
        val layout = spec.staticLayout
        val noteBounds = spec.noteRect
        if (layout != null && noteBounds != null) {
            canvas.save()
            val textX = ((spec.width - layout.width) / 2f)
            canvas.translate(textX, noteBounds.top.toFloat())
            layout.draw(canvas)
            canvas.restore()
        }

        return spec
    }

    fun computePreferredBitmapHeight(
        targetWidthPx: Int,
        normalizedNote: String,
        typeface: Typeface?
    ): Int {
        if (normalizedNote.isEmpty()) {
            return targetWidthPx
        }
        val outerPadding = (targetWidthPx * 0.06f).roundToInt().coerceAtLeast(24)
        val gap = (targetWidthPx * 0.035f).roundToInt().coerceAtLeast(16)
        val qrSize = (targetWidthPx - outerPadding * 2).coerceAtLeast(120)
        val maxTextWidth = (targetWidthPx - outerPadding * 2).coerceAtLeast(100)
        val layout = buildFittedNoteLayout(
            note = normalizedNote,
            textWidth = maxTextWidth,
            maxAllowedHeight = (targetWidthPx * 0.45f).roundToInt().coerceAtLeast(120),
            baseTextSize = (targetWidthPx * DEFAULT_TEXT_SIZE_RATIO).coerceIn(18f, 48f),
            minTextSize = (targetWidthPx * MIN_TEXT_SIZE_RATIO).coerceIn(12f, 24f),
            typeface = typeface
        )
        return outerPadding + qrSize + gap + layout.height + outerPadding
    }

    fun computeCardLayout(
        targetWidth: Int,
        targetHeight: Int,
        notes: String,
        notesPosition: NotesPosition,
        typeface: Typeface? = null
    ): CardLayoutSpec {
        val cleanNote = InputValidator.normalizeNotes(notes)
        val minSide = minOf(targetWidth, targetHeight)
        val outerPadding = (minSide * 0.06f).roundToInt().coerceAtLeast(20)

        if (cleanNote.isEmpty()) {
            // Case 1: No note -> QR centered alone, zero reserved space for missing notes
            val maxQrSide = (minOf(targetWidth, targetHeight) - outerPadding * 2).coerceAtLeast(100)
            val qrLeft = (targetWidth - maxQrSide) / 2
            val qrTop = (targetHeight - maxQrSide) / 2
            return CardLayoutSpec(
                width = targetWidth,
                height = targetHeight,
                qrRect = Rect(qrLeft, qrTop, qrLeft + maxQrSide, qrTop + maxQrSide),
                noteRect = null,
                normalizedNote = "",
                notesPosition = notesPosition,
                staticLayout = null
            )
        }

        val gap = (minSide * 0.035f).roundToInt().coerceAtLeast(14)
        val availableWidth = (targetWidth - outerPadding * 2).coerceAtLeast(100)
        val availableHeight = (targetHeight - outerPadding * 2).coerceAtLeast(140)
        // Reserve at most 36% of available height for long notes so QR stays clear and large
        val maxNoteHeight = (availableHeight * 0.36f).roundToInt().coerceAtLeast(48)

        val noteLayout = buildFittedNoteLayout(
            note = cleanNote,
            textWidth = availableWidth,
            maxAllowedHeight = maxNoteHeight,
            baseTextSize = (targetWidth * DEFAULT_TEXT_SIZE_RATIO).coerceIn(15f, 48f),
            minTextSize = (targetWidth * MIN_TEXT_SIZE_RATIO).coerceIn(10f, 24f),
            typeface = typeface
        )
        val noteHeight = noteLayout.height
        val remainingHeightForQr = (availableHeight - noteHeight - gap).coerceAtLeast(100)
        val qrSize = minOf(availableWidth, remainingHeightForQr)

        val totalBlockHeight = qrSize + gap + noteHeight
        val blockTop = ((targetHeight - totalBlockHeight) / 2).coerceAtLeast(outerPadding)
        val qrLeft = (targetWidth - qrSize) / 2
        val noteLeft = (targetWidth - noteLayout.width) / 2

        return when (notesPosition) {
            NotesPosition.ABOVE_QR -> {
                val noteRect = Rect(noteLeft, blockTop, noteLeft + noteLayout.width, blockTop + noteHeight)
                val qrTop = noteRect.bottom + gap
                val qrRect = Rect(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize)
                CardLayoutSpec(
                    width = targetWidth,
                    height = targetHeight,
                    qrRect = qrRect,
                    noteRect = noteRect,
                    normalizedNote = cleanNote,
                    notesPosition = notesPosition,
                    staticLayout = noteLayout
                )
            }
            NotesPosition.BELOW_QR -> {
                val qrRect = Rect(qrLeft, blockTop, qrLeft + qrSize, blockTop + qrSize)
                val noteTop = qrRect.bottom + gap
                val noteRect = Rect(noteLeft, noteTop, noteLeft + noteLayout.width, noteTop + noteHeight)
                CardLayoutSpec(
                    width = targetWidth,
                    height = targetHeight,
                    qrRect = qrRect,
                    noteRect = noteRect,
                    normalizedNote = cleanNote,
                    notesPosition = notesPosition,
                    staticLayout = noteLayout
                )
            }
        }
    }

    private fun buildFittedNoteLayout(
        note: String,
        textWidth: Int,
        maxAllowedHeight: Int,
        baseTextSize: Float,
        minTextSize: Float,
        typeface: Typeface?
    ): StaticLayout {
        var currentSize = baseTextSize
        var layout = createStaticLayout(note, textWidth, currentSize, typeface)

        while (layout.height > maxAllowedHeight && currentSize > minTextSize) {
            currentSize = (currentSize * 0.88f).coerceAtLeast(minTextSize)
            layout = createStaticLayout(note, textWidth, currentSize, typeface)
            if (currentSize <= minTextSize) break
        }
        return layout
    }

    private fun createStaticLayout(
        note: String,
        textWidth: Int,
        textSize: Float,
        typeface: Typeface?
    ): StaticLayout {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = NOTE_INK_COLOR
            this.textSize = textSize
            if (typeface != null) {
                this.typeface = typeface
            }
        }
        return StaticLayout.Builder
            .obtain(note, 0, note.length, textPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(0f, 1.25f)
            .setIncludePad(true)
            .build()
    }
}
