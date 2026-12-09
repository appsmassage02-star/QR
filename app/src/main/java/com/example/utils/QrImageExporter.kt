package com.example.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.qr.QrCodeGenerator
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

    private const val EXPORT_QR_SIZE_PX = 1400
    private const val SHARED_QR_DIR = "shared_qr"
    private const val PICTURES_SUBFOLDER = "PersonalQR"

    fun buildExportFileName(fullName: String, timestampMillis: Long = System.currentTimeMillis()): String {
        val safeName = fullName.trim()
            .replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
            .trim('_')
            .take(32)
            .ifEmpty { "personal_card" }
        return "QR_${safeName}_$timestampMillis.png"
    }

    suspend fun saveQrPngToGallery(
        context: Context,
        vCardContent: String,
        fullName: String
    ): ExportQrResult = withContext(Dispatchers.IO) {
        val fileName = buildExportFileName(fullName)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext ExportQrResult.RequiresSafDocument(fileName)
        }

        val bitmap = QrCodeGenerator.generateBitmap(
            content = vCardContent,
            sizePx = EXPORT_QR_SIZE_PX
        )
        try {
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
                } ?: throw IOException("تعذر فتح مسار الحفظ")

                val completedValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(itemUri, completedValues, null, null)
                ExportQrResult.Success(itemUri, fileName)
            } catch (e: Exception) {
                resolver.delete(itemUri, null, null)
                ExportQrResult.Failure(e.localizedMessage ?: "حدث خطأ أثناء حفظ الصورة")
            }
        } catch (e: Exception) {
            ExportQrResult.Failure(e.localizedMessage ?: "حدث خطأ غير متوقع أثناء الحفظ")
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    suspend fun writeQrPngToUri(
        context: Context,
        targetUri: Uri,
        vCardContent: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val bitmap = QrCodeGenerator.generateBitmap(
            content = vCardContent,
            sizePx = EXPORT_QR_SIZE_PX
        )
        try {
            context.contentResolver.openOutputStream(targetUri)?.use { stream ->
                val written = bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                if (!written) {
                    throw IOException("فشل حفظ ملف PNG")
                }
            } ?: throw IOException("تعذر فتح الوجهة المختارة للحفظ")
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    suspend fun createShareableQrUri(
        context: Context,
        vCardContent: String,
        fullName: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val bitmap = QrCodeGenerator.generateBitmap(
            content = vCardContent,
            sizePx = EXPORT_QR_SIZE_PX
        )
        try {
            val cacheFolder = File(context.cacheDir, SHARED_QR_DIR)
            if (!cacheFolder.exists() && !cacheFolder.mkdirs()) {
                throw IOException("تعذر إنشاء مجلد المشاركة المؤقت")
            }
            // Keep cache tidy by removing older shared QR files
            cacheFolder.listFiles()?.forEach { it.delete() }

            val fileName = buildExportFileName(fullName)
            val outputFile = File(cacheFolder, fileName)
            FileOutputStream(outputFile).use { stream ->
                val written = bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                if (!written) {
                    throw IOException("فشل إنشاء صورة QR للمشاركة")
                }
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outputFile
            )
            Result.success(uri)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }
}
