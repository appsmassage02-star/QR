package com.example.utils

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.R

object ShareHelper {

    fun buildShareQrImageIntent(
        context: Context,
        imageUri: Uri,
        ownerName: String
    ): Intent {
        val shareText = context.getString(R.string.qr_share_text, ownerName)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            putExtra(Intent.EXTRA_TEXT, shareText)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.qr_share_chooser_title))
            clipData = ClipData.newUri(context.contentResolver, "QR Code", imageUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(
            sendIntent,
            context.getString(R.string.qr_share_chooser_title)
        )
    }

    fun buildShareAppIntent(context: Context): Intent {
        val message = context.getString(R.string.share_app_text)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.app_name))
            putExtra(Intent.EXTRA_TEXT, message)
        }
        return Intent.createChooser(
            sendIntent,
            context.getString(R.string.share_app_chooser)
        )
    }
}
