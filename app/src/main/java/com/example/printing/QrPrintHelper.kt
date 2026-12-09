package com.example.printing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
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
import com.example.model.NotesPosition
import com.example.qr.QrCardRenderer
import com.example.qr.QrCodeGenerator
import java.io.FileOutputStream

object QrPrintHelper {

    fun printQrCard(
        context: Context,
        vCardContent: String,
        notes: String,
        notesPosition: NotesPosition
    ): Result<Unit> {
        return try {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return Result.failure(IllegalStateException("خدمة الطباعة غير متوفرة على هذا الجهاز"))

            val jobName = "PersonalQR_Card"
            val adapter = QrPrintDocumentAdapter(
                context = context,
                vCardContent = vCardContent,
                notes = notes,
                notesPosition = notesPosition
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
    private val notes: String,
    private val notesPosition: NotesPosition
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        pdfDocument?.close()
        pdfDocument = PrintedPdfDocument(context, newAttributes)

        if (cancellationSignal?.isCanceled == true) {
            pdfDocument?.close()
            pdfDocument = null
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

        var page: PdfDocument.Page? = null
        var qrBitmap: Bitmap? = null
        try {
            page = doc.startPage(0)
            if (cancellationSignal?.isCanceled == true) {
                doc.finishPage(page)
                page = null
                callback.onWriteCancelled()
                return
            }

            qrBitmap = QrCodeGenerator.generateBitmap(
                content = vCardContent,
                sizePx = 1200
            )
            val typeface = QrCardRenderer.loadNoteTypeface(context)
            drawCardOnCanvas(
                canvas = page.canvas,
                pageInfo = page.info,
                qrBitmap = qrBitmap,
                notes = notes,
                notesPosition = notesPosition,
                typeface = typeface
            )
            doc.finishPage(page)
            page = null

            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }

            FileOutputStream(destination.fileDescriptor).use { out ->
                doc.writeTo(out)
                out.flush()
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.localizedMessage ?: "تعذر كتابة ملف الطباعة")
        } finally {
            page?.let {
                runCatching { doc.finishPage(it) }
            }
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
         * Delegates printable page rendering to the unified QrCardRenderer so print output
         * strictly matches preview, PNG export, and sharing (QR + optional note only).
         */
        fun drawCardOnCanvas(
            canvas: Canvas,
            pageInfo: PdfDocument.PageInfo,
            qrBitmap: Bitmap,
            notes: String,
            notesPosition: NotesPosition,
            typeface: Typeface? = null
        ): QrCardRenderer.CardLayoutSpec {
            return QrCardRenderer.drawCardOnCanvas(
                canvas = canvas,
                targetWidth = pageInfo.pageWidth,
                targetHeight = pageInfo.pageHeight,
                qrBitmap = qrBitmap,
                notes = notes,
                notesPosition = notesPosition,
                typeface = typeface
            )
        }
    }
}
