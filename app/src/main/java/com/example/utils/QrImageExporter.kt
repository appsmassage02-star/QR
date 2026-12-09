package com.example.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.model.NotesPosition
import com.example.qr.QrCardRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

sealed class ExportQrResult {
    data class Success(val uri: Uri, val fileName: String) : ExportQrResult()
    data class RequiresSafDocument(val suggestedFileName: String) : ExportQrResult()
    data class Failure(val reason: String) : ExportQrResult()
}

object QrImageExporter {

    private const val EXPORT_CARD_WIDTH_PX = 1400
    private const val EXPORT_QR_SOURCE_PX = 1200
    private const val SHARED_QR_DIR = "shared_qr"
    private const val PICTURES_SUBFOLDER = "PersonalQR"

    fun buildExportFileName(timestampMillis: Long = System.currentTimeMillis()): String {
        return "PersonalQR_$timestampMillis.png"
    }

    suspend fun saveQrPngToGallery(
        context: Context,
        vCardContent: String,
        notes: String,
        notesPosition: NotesPosition
    ): ExportQrResult = withContext(Dispatchers.IO) {
        val fileName = buildExportFileName()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext ExportQrResult.RequiresSafDocument(fileName)
        }

        var bitmap: Bitmap? = null
        try {
            bitmap = QrCardRenderer.renderCardBitmap(
                context = context,
                vCardContent = vCardContent,
                notes = notes,
                notesPosition = notesPosition,
                targetWidthPx = EXPORT_CARD_WIDTH_PX,
                qrSourceSizePx = EXPORT_QR_SOURCE_PX
            )

            val resolver = context.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/$PICTURES_SUBFOLDER"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }

            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, contentValues)
                ?: return@withContext ExportQrResult.Failure("تعذر إنشاء ملف الصورة في المعرض")

            try {
                resolver.openOutputStream(itemUri)?.use { stream ->
                    val written = bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    if (!written) {
                        throw IOException("فشل ضغط الصورة بصيغة PNG")
                    }
                    stream.flush()
                } ?: throw IOException("تعذر فتح مسار الحفظ")

                val completedValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, completedValues, null, null)
                ExportQrResult.Success(itemUri, fileName)
            } catch (e: Exception) {
                runCatching { resolver.delete(itemUri, null, null) }
                ExportQrResult.Failure(e.localizedMessage ?: "حدث خطأ أثناء حفظ الصورة")
            }
        } catch (e: Exception) {
            ExportQrResult.Failure(e.localizedMessage ?: "حدث خطأ غير متوقع أثناء الحفظ")
        } finally {
            bitmap?.let {
                if (!it.isRecycled) it.recycle()
            }
        }
    }

    suspend fun writeQrPngToUri(
        context: Context,
        targetUri: Uri,
        vCardContent: String,
        notes: String,
        notesPosition: NotesPosition
    ): Result<Unit> = withContext(Dispatchers.IO) {
        var bitmap: Bitmap? = null
        try {
            bitmap = QrCardRenderer.renderCardBitmap(
                context = context,
                vCardContent = vCardContent,
                notes = notes,
                notesPosition = notesPosition,
                targetWidthPx = EXPORT_CARD_WIDTH_PX,
                qrSourceSizePx = EXPORT_QR_SOURCE_PX
            )
            context.contentResolver.openOutputStream(targetUri)?.use { stream ->
                val written = bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                if (!written) {
                    throw IOException("فشل حفظ ملف PNG")
                }
                stream.flush()
            } ?: throw IOException("تعذر فتح الوجهة المختارة للحفظ")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            bitmap?.let {
                if (!it.isRecycled) it.recycle()
            }
        }
    }

    suspend fun createShareableQrUri(
        context: Context,
        vCardContent: String,
        notes: String,
        notesPosition: NotesPosition
    ): Result<Uri> = withContext(Dispatchers.IO) {
        var bitmap: Bitmap? = null
        var outputFile: File? = null
        try {
            bitmap = QrCardRenderer.renderCardBitmap(
                context = context,
                vCardContent = vCardContent,
                notes = notes,
                notesPosition = notesPosition,
                targetWidthPx = EXPORT_CARD_WIDTH_PX,
                qrSourceSizePx = EXPORT_QR_SOURCE_PX
            )
            val cacheFolder = File(context.cacheDir, SHARED_QR_DIR)
            if (!cacheFolder.exists() && !cacheFolder.mkdirs()) {
                throw IOException("تعذر إنشاء مجلد المشاركة المؤقت")
            }
            cacheFolder.listFiles()?.forEach { it.delete() }

            val fileName = buildExportFileName()
            outputFile = File(cacheFolder, fileName)
            FileOutputStream(outputFile).use { stream ->
                val written = bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                if (!written) {
                    throw IOException("فشل إنشاء صورة QR للمشاركة")
                }
                stream.flush()
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outputFile
            )
            Result.success(uri)
        } catch (e: Exception) {
            outputFile?.let { file ->
                if (file.exists()) file.delete()
            }
            Result.failure(e)
        } finally {
            bitmap?.let {
                if (!it.isRecycled) it.recycle()
            }
        }
    }
}
