package com.example.printing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import com.example.qr.QrCodeGenerator
import java.io.FileOutputStream
import java.io.IOException

object QrPrintHelper {

    fun printQrCard(
        context: Context,
        vCardContent: String,
        ownerName: String,
        primaryPhone: String
    ): Result<Unit> {
        return try {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return Result.failure(IllegalStateException("خدمة الطباعة غير متوفرة على هذا الجهاز"))

            val jobName = "QR_الشخصي_${ownerName.ifBlank { "Card" }}"
            val adapter = QrPrintDocumentAdapter(
                context = context,
                vCardContent = vCardContent,
                ownerName = ownerName,
                primaryPhone = primaryPhone
            )
            val attributes = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
                .build()

            printManager.print(jobName, adapter, attributes)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

class QrPrintDocumentAdapter(
    private val context: Context,
    private val vCardContent: String,
    private val ownerName: String,
    private val primaryPhone: String
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null
    private var printAttributes: PrintAttributes? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        pdfDocument = PrintedPdfDocument(context, newAttributes)
        printAttributes = newAttributes

        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }

        val info = PrintDocumentInfo.Builder("personal_qr_card.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(1)
            .build()

        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val doc = pdfDocument ?: run {
            callback.onWriteFailed("لم يتم تهيئة مستند الطباعة")
            return
        }

        val page = doc.startPage(0)
        if (cancellationSignal?.isCanceled == true) {
            doc.close()
            pdfDocument = null
            callback.onWriteCancelled()
            return
        }

        var qrBitmap: Bitmap? = null
        try {
            qrBitmap = QrCodeGenerator.generateBitmap(
                content = vCardContent,
                sizePx = 1200
            )
            drawCardOnCanvas(
                canvas = page.canvas,
                pageInfo = page.info,
                qrBitmap = qrBitmap,
                ownerName = ownerName,
                primaryPhone = primaryPhone
            )
            doc.finishPage(page)

            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message ?: "تعذر كتابة ملف الطباعة")
        } finally {
            qrBitmap?.let {
                if (!it.isRecycled) it.recycle()
            }
            doc.close()
            pdfDocument = null
        }
    }

    override fun onFinish() {
        pdfDocument?.close()
        pdfDocument = null
    }

    companion object {
        /**
         * Draws a clean white printable page with the QR code centered, owner name below QR,
         * and primary phone number below the name.
         * Uses nearest-neighbor bitmap drawing (isFilterBitmap = false) so QR modules stay sharp.
         */
        fun drawCardOnCanvas(
            canvas: Canvas,
            pageInfo: PdfDocument.PageInfo,
            qrBitmap: Bitmap,
            ownerName: String,
            primaryPhone: String
        ) {
            val pageWidth = pageInfo.pageWidth.toFloat()
            val pageHeight = pageInfo.pageHeight.toFloat()

            // 1. Pure white page background
            val backgroundPaint = Paint().apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            canvas.drawRect(0f, 0f, pageWidth, pageHeight, backgroundPaint)

            // 2. Crisp square QR code centered horizontally and vertically balanced
            val maxQrSide = (minOf(pageWidth, pageHeight) * 0.56f).toInt().coerceAtLeast(120)
            val qrLeft = ((pageWidth - maxQrSide) / 2f).toInt()
            val qrTop = ((pageHeight * 0.44f) - (maxQrSide / 2f)).toInt().coerceAtLeast(36)
            val destRect = Rect(qrLeft, qrTop, qrLeft + maxQrSide, qrTop + maxQrSide)

            val bitmapPaint = Paint().apply {
                isFilterBitmap = false
                isAntiAlias = false
                isDither = false
            }
            canvas.drawBitmap(qrBitmap, null, destRect, bitmapPaint)

            // 3. Owner name centered below QR
            val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = (pageWidth * 0.042f).coerceIn(18f, 34f)
            }
            val centerX = pageWidth / 2f
            val nameY = destRect.bottom + (pageHeight * 0.055f)
            canvas.drawText(ownerName.trim(), centerX, nameY, namePaint)

            // 4. Primary phone number centered below name
            val phonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                textSize = (pageWidth * 0.032f).coerceIn(14f, 26f)
            }
            val phoneY = nameY + (pageHeight * 0.042f)
            canvas.drawText(primaryPhone.trim(), centerX, phoneY, phonePaint)
        }
    }
}
