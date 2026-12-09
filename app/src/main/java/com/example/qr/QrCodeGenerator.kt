package com.example.qr

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

class QrCapacityExceededException(
    message: String = "حجم البيانات المدخلة يتجاوز السعة القصوى لرمز QR. يرجى اختصار بعض الحقول ثم المحاولة مرة أخرى.",
    cause: Throwable? = null
) : IllegalArgumentException(message, cause)

class QrGenerationException(
    message: String = "تعذر توليد رمز QR للبيانات المدخلة.",
    cause: Throwable? = null
) : RuntimeException(message, cause)

/**
 * Generates high-contrast, crisp QR code bitmaps locally using ZXing with UTF-8 encoding,
 * M-level error correction suitable for printing, and a clean Quiet Zone margin.
 */
object QrCodeGenerator {

    private const val DEFAULT_QUIET_ZONE_MODULES = 4

    // QR Version 40 UTF-8 max binary capacity with ErrorCorrectionLevel.M is 2331 bytes;
    // reserve headroom for UTF-8 ECI header bytes so invalid/partial QR codes are never produced.
    const val MAX_UTF8_BYTES_ERROR_CORRECTION_M = 2320

    fun generateBitmap(
        content: String,
        sizePx: Int = 1024,
        quietZoneModules: Int = DEFAULT_QUIET_ZONE_MODULES,
        errorCorrectionLevel: ErrorCorrectionLevel = ErrorCorrectionLevel.M
    ): Bitmap {
        if (content.isBlank()) {
            throw QrGenerationException("لا توجد بيانات صالحة لتوليد رمز QR.")
        }
        if (sizePx <= 0) {
            throw QrGenerationException("أبعاد رمز QR غير صالحة.")
        }

        val utf8ByteLength = content.toByteArray(Charsets.UTF_8).size
        if (errorCorrectionLevel == ErrorCorrectionLevel.M &&
            utf8ByteLength > MAX_UTF8_BYTES_ERROR_CORRECTION_M
        ) {
            throw QrCapacityExceededException()
        }

        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to errorCorrectionLevel,
            EncodeHintType.MARGIN to quietZoneModules
        )

        val bitMatrix = try {
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        } catch (e: WriterException) {
            val msg = e.message.orEmpty()
            if (msg.contains("Data too big", ignoreCase = true) ||
                msg.contains("too large", ignoreCase = true)
            ) {
                throw QrCapacityExceededException(cause = e)
            }
            throw QrGenerationException("تعذر ترميز البيانات داخل رمز QR.", e)
        } catch (e: Exception) {
            throw QrGenerationException("حدث خطأ غير متوقع أثناء توليد رمز QR.", e)
        }

        val width = bitMatrix.width
        val height = bitMatrix.height
        if (width <= 0 || height <= 0) {
            throw QrGenerationException("رمز QR الناتج غير صالح.")
        }

        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                pixels[rowOffset + x] = if (bitMatrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }
}
