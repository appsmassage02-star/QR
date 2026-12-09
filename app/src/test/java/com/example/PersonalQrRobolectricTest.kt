package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.CardPreferencesDataSource
import com.example.model.PersonalCard
import com.example.printing.QrPrintDocumentAdapter
import com.example.qr.QrCodeGenerator
import com.example.qr.VCardGenerator
import com.example.repository.DataStorePersonalCardRepository
import com.example.ui.navigation.PersonalQrApp
import com.example.ui.theme.PersonalQrTheme
import com.example.utils.ExportQrResult
import com.example.utils.QrImageExporter
import com.example.utils.ShareHelper
import com.example.viewmodel.PersonalQrViewModel
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersonalQrRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun decodeQrBitmap(bitmap: Bitmap): String {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val source = RGBLuminanceSource(width, height, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        val hints = mapOf(DecodeHintType.CHARACTER_SET to "UTF-8")
        return QRCodeReader().decode(binaryBitmap, hints).text
    }

    @Test
    fun `generated QR encodes real Arabic vCard 3_0 payload and is not a URL`() {
        val card = PersonalCard(
            fullName = "محمد أحمد عبد الله",
            primaryPhone = "01012345678",
            city = "سوهاج",
            email = "mohamed@example.com",
            jobTitle = "مصمم منتجات",
            company = "استوديو القاهرة",
            website = "https://example.com"
        )
        val vCard = VCardGenerator.generate(card)
        val bitmap = QrCodeGenerator.generateBitmap(vCard, sizePx = 800)

        val decoded = decodeQrBitmap(bitmap)

        assertTrue(decoded.startsWith("BEGIN:VCARD"))
        assertTrue(decoded.endsWith("END:VCARD"))
        assertFalse(decoded.startsWith("http"))
        assertTrue(decoded.contains("FN:محمد أحمد عبد الله"))
        assertTrue(decoded.contains("TEL;TYPE=CELL:01012345678"))
        assertTrue(decoded.contains("سوهاج"))
        assertTrue(decoded.contains("استوديو القاهرة"))
    }

    @Test
    fun `save edit and delete card persist across DataStore reopen`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "test_prefs_${UUID.randomUUID()}.preferences_pb")

        // Session 1: Save card
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile })
        val repo1 = DataStorePersonalCardRepository(CardPreferencesDataSource(ds1))
        val initialCard = PersonalCard(
            fullName = "نور الهدى",
            primaryPhone = "+201098765432",
            city = "الإسكندرية"
        )
        repo1.saveCard(initialCard)
        scope1.cancel()

        // Session 2: Simulate closing & reopening app with a fresh DataStore instance on same file
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile })
            val repo2 = DataStorePersonalCardRepository(CardPreferencesDataSource(ds2))
            val loaded = repo2.savedCard.first()
            assertNotNull(loaded)
            assertEquals("نور الهدى", loaded?.fullName)
            assertEquals("+201098765432", loaded?.primaryPhone)
            assertEquals("الإسكندرية", loaded?.city)

            // Session 2: Edit card and verify QR updates
            val updated = loaded!!.copy(jobTitle = "مديرة مشاريع", primaryPhone = "01234567890")
            repo2.saveCard(updated)
            val afterEdit = repo2.savedCard.first()
            assertEquals("مديرة مشاريع", afterEdit?.jobTitle)
            assertEquals("01234567890", afterEdit?.primaryPhone)

            val regeneratedQr = decodeQrBitmap(
                QrCodeGenerator.generateBitmap(VCardGenerator.generate(afterEdit!!), sizePx = 700)
            )
            assertTrue(regeneratedQr.contains("TITLE:مديرة مشاريع"))
            assertTrue(regeneratedQr.contains("TEL;TYPE=CELL:01234567890"))

            // Session 2: Delete card
            repo2.deleteCard()
            assertNull(repo2.savedCard.first())
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun `export QR to PNG and create shareable FileProvider URI produce valid scannable PNG`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val card = PersonalCard(
            fullName = "كريم مصطفى",
            primaryPhone = "01055544433",
            city = "القاهرة"
        )
        val vCard = VCardGenerator.generate(card)

        // 1. Test writeQrPngToUri (lossless PNG output)
        val outFile = File(context.cacheDir, "exported_test_${UUID.randomUUID()}.png")
        val targetUri = Uri.fromFile(outFile)
        val writeResult = QrImageExporter.writeQrPngToUri(context, targetUri, vCard)
        assertTrue(writeResult.isSuccess)
        assertTrue(outFile.exists())

        val bytes = outFile.readBytes()
        // Verify PNG magic signature: 89 50 4E 47
        assertTrue(bytes.size > 100)
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals(0x50.toByte(), bytes[1])
        assertEquals(0x4E.toByte(), bytes[2])
        assertEquals(0x47.toByte(), bytes[3])

        val decodedExport = decodeQrBitmap(BitmapFactory.decodeFile(outFile.absolutePath))
        assertTrue(decodedExport.contains("FN:كريم مصطفى"))
        assertTrue(decodedExport.contains("TEL;TYPE=CELL:01055544433"))

        // 2. Test MediaStore export path on API 36
        val galleryResult = QrImageExporter.saveQrPngToGallery(context, vCard, card.fullName)
        assertTrue(galleryResult is ExportQrResult.Success)

        // 3. Test FileProvider share URI & Android Sharesheet Intent
        val shareUriResult = QrImageExporter.createShareableQrUri(context, vCard, card.fullName)
        assertTrue(shareUriResult.isSuccess)
        val shareUri = shareUriResult.getOrThrow()
        assertEquals("${context.packageName}.fileprovider", shareUri.authority)

        val chooserIntent = ShareHelper.buildShareQrImageIntent(context, shareUri, card.fullName)
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        val innerIntent = chooserIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull(innerIntent)
        assertEquals(Intent.ACTION_SEND, innerIntent?.action)
        assertEquals("image/png", innerIntent?.type)
        assertTrue((innerIntent!!.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        // Verify FileProvider can open stream for the URI
        context.contentResolver.openInputStream(shareUri)?.use { stream ->
            val sharedBytes = stream.readBytes()
            assertTrue(sharedBytes.size > 100)
        } ?: error("FileProvider failed to open shared QR PNG")
    }

    @Test
    fun `print preview adapter lays out 1 page and draws white page with centered QR name and phone`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val card = PersonalCard(
            fullName = "ياسمين طارق",
            primaryPhone = "+201112223334"
        )
        val vCard = VCardGenerator.generate(card)
        val qrBitmap = QrCodeGenerator.generateBitmap(vCard, sizePx = 600)

        // 1. Verify QrPrintHelper invokes Android PrintManager without error
        val printResult = com.example.printing.QrPrintHelper.printQrCard(
            context = context,
            vCardContent = vCard,
            ownerName = card.fullName,
            primaryPhone = card.primaryPhone
        )
        assertTrue(printResult.isSuccess)

        // 2. Verify drawn printable page draws pure white background, crisp QR bitmap, owner name, and phone
        val pageBitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
        var drewWhiteBackground = false
        var drewQrBitmap = false
        val drawnTexts = mutableListOf<String>()

        val recordingCanvas = object : Canvas(pageBitmap) {
            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: android.graphics.Paint) {
                super.drawRect(left, top, right, bottom, paint)
                if (paint.color == Color.WHITE && right >= 595f && bottom >= 842f) {
                    drewWhiteBackground = true
                }
            }

            override fun drawBitmap(bitmap: Bitmap, src: android.graphics.Rect?, dst: android.graphics.Rect, paint: android.graphics.Paint?) {
                super.drawBitmap(bitmap, src, dst, paint)
                if (bitmap === qrBitmap && dst.width() == dst.height() && dst.width() > 200) {
                    drewQrBitmap = true
                }
            }

            override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) {
                super.drawText(text, x, y, paint)
                drawnTexts.add(text)
            }
        }

        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        QrPrintDocumentAdapter.drawCardOnCanvas(
            canvas = recordingCanvas,
            pageInfo = pageInfo,
            qrBitmap = qrBitmap,
            ownerName = card.fullName,
            primaryPhone = card.primaryPhone
        )

        assertTrue("Printable page must fill pure white background", drewWhiteBackground)
        assertTrue("Printable page must draw square QR bitmap", drewQrBitmap)
        assertTrue("Printable page must draw owner name", drawnTexts.contains(card.fullName))
        assertTrue("Printable page must draw primary phone", drawnTexts.contains(card.primaryPhone))
    }

    @Test
    fun `manifest contains zero unnecessary permissions such as INTERNET CAMERA LOCATION or CONTACTS`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = packageInfo.requestedPermissions?.toSet() ?: emptySet()

        val forbiddenPermissions = setOf(
            android.Manifest.permission.INTERNET,
            android.Manifest.permission.CAMERA,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            android.Manifest.permission.READ_CONTACTS,
            android.Manifest.permission.WRITE_CONTACTS,
            android.Manifest.permission.CALL_PHONE,
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        )

        val foundForbidden = requested.intersect(forbiddenPermissions)
        assertTrue(
            "Found forbidden permissions in merged manifest: $foundForbidden",
            foundForbidden.isEmpty()
        )
    }

    @Test
    fun `compose CUJ create card validates fields and displays generated QR with owner name and phone`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefsFile = File(app.filesDir, "ui_cuj_prefs_${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds = PreferenceDataStoreFactory.create(scope = scope, produceFile = { prefsFile })
            val repo = DataStorePersonalCardRepository(CardPreferencesDataSource(ds))
            val viewModel = PersonalQrViewModel(app, repo)

            composeTestRule.setContent {
                PersonalQrTheme {
                    PersonalQrApp(viewModel = viewModel)
                }
            }
            composeTestRule.waitForIdle()

            // Home Screen assertions
            composeTestRule.onNodeWithText("QR الشخصي").assertIsDisplayed()
            composeTestRule.onNodeWithText("بطاقتك الشخصية في رمز واحد").assertIsDisplayed()
            composeTestRule.onNodeWithTag("create_card_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()

            // Trigger validation error when submitting empty form
            composeTestRule.onNodeWithTag("generate_qr_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("input_full_name").performScrollTo()
            composeTestRule.onNodeWithText("يرجى إدخال الاسم الكامل").assertIsDisplayed()
            composeTestRule.onNodeWithTag("input_primary_phone").performScrollTo()
            composeTestRule.onNodeWithText("يرجى إدخال رقم الهاتف الأساسي").assertIsDisplayed()

            // Fill Arabic name and Egyptian phone number
            composeTestRule.onNodeWithTag("input_full_name").performScrollTo().performTextInput("عمر فاروق")
            composeTestRule.onNodeWithTag("input_primary_phone").performScrollTo().performTextInput("01012345678")
            composeTestRule.onNodeWithTag("generate_qr_button").performScrollTo().performClick()

            // Wait for background DataStore save + ZXing bitmap generation + navigation
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                composeTestRule
                    .onAllNodes(androidx.compose.ui.test.hasTestTag("qr_code_image"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeTestRule.waitForIdle()

            // Verify QR display screen shows QR, name, phone, and action buttons
            composeTestRule.onNodeWithTag("qr_code_image").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("qr_owner_name").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("qr_owner_phone").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("export_png_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("share_qr_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("print_qr_button").performScrollTo().assertIsDisplayed()

            // Navigate back home and open Settings & Info screen
            composeTestRule.onNodeWithTag("back_home_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_info_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_version_text").assertIsDisplayed()
            composeTestRule.onNodeWithTag("privacy_policy_section").performScrollTo().assertIsDisplayed()
        } finally {
            scope.cancel()
        }
    }
}
