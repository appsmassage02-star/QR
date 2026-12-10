package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.CardPreferencesDataSource
import com.example.model.NotesPosition
import com.example.model.PersonalCard
import com.example.printing.QrPrintDocumentAdapter
import com.example.printing.QrPrintHelper
import com.example.qr.QrCapacityExceededException
import com.example.qr.QrCardRenderer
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
import android.os.Looper
import com.example.viewmodel.UiEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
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
            website = "https://example.com",
            notes = "ملاحظة لا تدخل في الكود"
        )
        val vCard = VCardGenerator.generate(card)
        val bitmap = QrCodeGenerator.generateBitmap(vCard, sizePx = 800)

        val decoded = decodeQrBitmap(bitmap).replace("\r\n ", "")

        assertTrue(decoded.startsWith("BEGIN:VCARD"))
        assertTrue(decoded.endsWith("END:VCARD"))
        assertFalse(decoded.startsWith("http"))
        assertTrue(decoded.contains("FN:محمد أحمد عبد الله"))
        assertTrue(decoded.contains("TEL;TYPE=CELL:01012345678"))
        assertTrue(decoded.contains("سوهاج"))
        assertTrue(decoded.contains("استوديو القاهرة"))
        assertFalse(decoded.contains("ملاحظة لا تدخل في الكود"))
    }

    @Test
    fun `capacity overflow throws QrCapacityExceededException with Arabic message and ViewModel resets isBusy`() = runBlocking {
        val hugeField = "أ".repeat(1500)
        val oversizedCard = PersonalCard(
            fullName = "محمد علي",
            primaryPhone = "01012345678",
            company = hugeField,
            streetAddress = hugeField
        )
        val vCard = VCardGenerator.generate(oversizedCard)

        try {
            QrCodeGenerator.generateBitmap(vCard, sizePx = 800)
            fail("Expected QrCapacityExceededException for oversized vCard")
        } catch (ex: QrCapacityExceededException) {
            assertTrue(ex.message.orEmpty().contains("السعة"))
        }

        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefsFile = File(app.filesDir, "overflow_prefs_${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val emittedMessages = mutableListOf<String>()
        try {
            val ds = PreferenceDataStoreFactory.create(scope = scope, produceFile = { prefsFile })
            val repo = DataStorePersonalCardRepository(CardPreferencesDataSource(ds))
            val vm = PersonalQrViewModel(app, repo)
            val collectorJob = scope.launch {
                vm.events.collect { event ->
                    if (event is UiEvent.ShowMessage) {
                        emittedMessages += event.message
                    }
                }
            }
            vm.updateDraft { oversizedCard }
            vm.saveAndGenerateQr()

            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline &&
                (vm.uiState.value.isBusy || emittedMessages.isEmpty())
            ) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(20)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            collectorJob.cancel()

            assertFalse(vm.uiState.value.isBusy)
            assertNull(vm.uiState.value.qrBitmap)
            assertTrue(emittedMessages.any { it.contains("السعة") })
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `legacy DataStore without notes keys migrates safely with empty notes and BELOW_QR default`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "legacy_prefs_${UUID.randomUUID()}.preferences_pb")

        // Write legacy schema (only old keys, no notes / notes_position)
        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile })
        ds1.edit { prefs ->
            prefs[booleanPreferencesKey("has_saved_card")] = true
            prefs[stringPreferencesKey("full_name")] = "خالد إبراهيم"
            prefs[stringPreferencesKey("primary_phone")] = "01099887766"
            prefs[stringPreferencesKey("city")] = "الجيزة"
        }
        scope1.cancel()

        // Reopen with updated CardPreferencesDataSource
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile })
            val repo = DataStorePersonalCardRepository(CardPreferencesDataSource(ds2))
            val loaded = repo.savedCard.first()
            assertNotNull(loaded)
            assertEquals("خالد إبراهيم", loaded?.fullName)
            assertEquals("01099887766", loaded?.primaryPhone)
            assertEquals("الجيزة", loaded?.city)
            assertEquals("", loaded?.notes)
            assertEquals(NotesPosition.BELOW_QR, loaded?.notesPosition)
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun `save multiline Arabic notes ABOVE_QR and BELOW_QR edit clear and delete persist across DataStore reopen`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsFile = File(context.filesDir, "notes_prefs_${UUID.randomUUID()}.preferences_pb")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { prefsFile })
        val repo1 = DataStorePersonalCardRepository(CardPreferencesDataSource(ds1))
        val multilineNote = "يمكنك الاتصال بي في أوقات العمل الرسمية.\nمن 9 صباحًا إلى 5 مساءً."
        repo1.saveCard(
            PersonalCard(
                fullName = "نور الهدى",
                primaryPhone = "+201098765432",
                city = "الإسكندرية",
                notes = multilineNote,
                notesPosition = NotesPosition.ABOVE_QR
            )
        )
        scope1.cancel()

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { prefsFile })
            val repo2 = DataStorePersonalCardRepository(CardPreferencesDataSource(ds2))
            val loaded = repo2.savedCard.first()
            assertNotNull(loaded)
            assertEquals(multilineNote, loaded?.notes)
            assertEquals(NotesPosition.ABOVE_QR, loaded?.notesPosition)

            // Change position to BELOW_QR without re-entering contact fields
            repo2.saveCard(loaded!!.copy(notesPosition = NotesPosition.BELOW_QR))
            val afterPosChange = repo2.savedCard.first()
            assertEquals("نور الهدى", afterPosChange?.fullName)
            assertEquals(multilineNote, afterPosChange?.notes)
            assertEquals(NotesPosition.BELOW_QR, afterPosChange?.notesPosition)

            // Delete only the note without losing contact fields
            repo2.saveCard(afterPosChange!!.copy(notes = ""))
            val afterNoteClear = repo2.savedCard.first()
            assertEquals("نور الهدى", afterNoteClear?.fullName)
            assertEquals("+201098765432", afterNoteClear?.primaryPhone)
            assertEquals("", afterNoteClear?.notes)

            // Delete whole card
            repo2.deleteCard()
            assertNull(repo2.savedCard.first())
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun `unified renderer handles no-note ABOVE_QR and BELOW_QR layouts cleanly without clipping or overlap`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val card = PersonalCard(
            fullName = "طارق محمود",
            primaryPhone = "01012345678"
        )
        val vCard = VCardGenerator.generate(card)
        val qrSource = QrCodeGenerator.generateBitmap(vCard, sizePx = 600)

        // Case 1: Empty or whitespace-only note -> QR alone, square bitmap, no reserved note space
        val noNoteSpec = QrCardRenderer.computeCardLayout(
            targetWidth = 1000,
            targetHeight = 1000,
            notes = "   \n   ",
            notesPosition = NotesPosition.BELOW_QR
        )
        assertNull(noNoteSpec.noteRect)
        assertEquals("", noNoteSpec.normalizedNote)
        assertEquals(noNoteSpec.qrRect.width(), noNoteSpec.qrRect.height())
        val noNoteBitmap = QrCardRenderer.renderCardBitmap(
            context = context,
            vCardContent = vCard,
            notes = "",
            notesPosition = NotesPosition.ABOVE_QR,
            targetWidthPx = 900,
            qrSourceSizePx = 700
        )
        assertEquals(noNoteBitmap.width, noNoteBitmap.height)
        assertTrue(decodeQrBitmap(noNoteBitmap).contains("FN:طارق محمود"))

        // Case 2: ABOVE_QR -> note strictly above QR, no overlap, QR remains square & scannable
        val noteText = "يمكنك الاتصال بي في أوقات العمل الرسمية.\nشكرًا لتواصلك."
        val aboveSpec = QrCardRenderer.computeCardLayout(
            targetWidth = 1000,
            targetHeight = 1300,
            notes = noteText,
            notesPosition = NotesPosition.ABOVE_QR
        )
        assertNotNull(aboveSpec.noteRect)
        assertTrue(aboveSpec.noteRect!!.bottom < aboveSpec.qrRect.top)
        assertEquals(aboveSpec.qrRect.width(), aboveSpec.qrRect.height())
        val aboveBitmap = QrCardRenderer.renderCardBitmap(
            context = context,
            vCardContent = vCard,
            notes = noteText,
            notesPosition = NotesPosition.ABOVE_QR,
            targetWidthPx = 900,
            qrSourceSizePx = 700
        )
        assertTrue(aboveBitmap.height > aboveBitmap.width)
        assertTrue(decodeQrBitmap(aboveBitmap).contains("FN:طارق محمود"))

        // Case 3: BELOW_QR -> QR strictly above note, no overlap, QR remains square & scannable
        val belowSpec = QrCardRenderer.computeCardLayout(
            targetWidth = 1000,
            targetHeight = 1300,
            notes = noteText,
            notesPosition = NotesPosition.BELOW_QR
        )
        assertNotNull(belowSpec.noteRect)
        assertTrue(belowSpec.qrRect.bottom < belowSpec.noteRect!!.top)
        assertEquals(belowSpec.qrRect.width(), belowSpec.qrRect.height())
        val belowBitmap = QrCardRenderer.renderCardBitmap(
            context = context,
            vCardContent = vCard,
            notes = noteText,
            notesPosition = NotesPosition.BELOW_QR,
            targetWidthPx = 900,
            qrSourceSizePx = 700
        )
        assertTrue(belowBitmap.height > belowBitmap.width)
        assertTrue(decodeQrBitmap(belowBitmap).contains("FN:طارق محمود"))

        qrSource.recycle()
    }

    @Test
    fun `export PNG SAF MediaStore and FileProvider share match unified output without personal text outside QR`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val card = PersonalCard(
            fullName = "كريم مصطفى",
            primaryPhone = "01055544433",
            city = "القاهرة",
            notes = "يمكنك الاتصال بي في أوقات العمل الرسمية.",
            notesPosition = NotesPosition.ABOVE_QR
        )
        val vCard = VCardGenerator.generate(card)

        // 1. Test SAF writeQrPngToUri
        val outFile = File(context.cacheDir, "exported_test_${UUID.randomUUID()}.png")
        val targetUri = Uri.fromFile(outFile)
        val writeResult = QrImageExporter.writeQrPngToUri(
            context = context,
            targetUri = targetUri,
            vCardContent = vCard,
            notes = card.notes,
            notesPosition = card.notesPosition
        )
        assertTrue(writeResult.isSuccess)
        val bytes = outFile.readBytes()
        assertEquals(0x89.toByte(), bytes[0])
        assertEquals(0x50.toByte(), bytes[1])
        assertEquals(0x4E.toByte(), bytes[2])
        assertEquals(0x47.toByte(), bytes[3])

        val decodedExport = decodeQrBitmap(BitmapFactory.decodeFile(outFile.absolutePath))
        assertTrue(decodedExport.contains("FN:كريم مصطفى"))
        assertFalse(decodedExport.contains(card.notes))

        // 2. Test MediaStore export
        val galleryResult = QrImageExporter.saveQrPngToGallery(
            context = context,
            vCardContent = vCard,
            notes = card.notes,
            notesPosition = card.notesPosition
        )
        assertTrue(galleryResult is ExportQrResult.Success)

        // 3. Test FileProvider share URI & Intent (must not include owner name/phone in EXTRA_TEXT)
        val shareUriResult = QrImageExporter.createShareableQrUri(
            context = context,
            vCardContent = vCard,
            notes = card.notes,
            notesPosition = card.notesPosition
        )
        assertTrue(shareUriResult.isSuccess)
        val shareUri = shareUriResult.getOrThrow()
        assertEquals("${context.packageName}.fileprovider", shareUri.authority)

        val chooserIntent = ShareHelper.buildShareQrImageIntent(context, shareUri)
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        val innerIntent = chooserIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull(innerIntent)
        assertEquals(Intent.ACTION_SEND, innerIntent?.action)
        assertEquals("image/png", innerIntent?.type)
        assertNull(innerIntent?.getStringExtra(Intent.EXTRA_TEXT))
        assertTrue((innerIntent!!.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun `print adapter draws white page with QR and optional note only and zero personal contact text`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val card = PersonalCard(
            fullName = "ياسمين طارق",
            primaryPhone = "+201112223334",
            notes = "يمكنك الاتصال بي في أوقات العمل الرسمية.",
            notesPosition = NotesPosition.BELOW_QR
        )
        val vCard = VCardGenerator.generate(card)
        val qrBitmap = QrCodeGenerator.generateBitmap(vCard, sizePx = 600)

        val printResult = QrPrintHelper.printQrCard(
            context = context,
            vCardContent = vCard,
            notes = card.notes,
            notesPosition = card.notesPosition
        )
        assertTrue(printResult.isSuccess)

        val pageBitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
        var drewWhiteBackground = false
        var drewQrBitmap = false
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
        }

        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val spec = QrPrintDocumentAdapter.drawCardOnCanvas(
            canvas = recordingCanvas,
            pageInfo = pageInfo,
            qrBitmap = qrBitmap,
            notes = card.notes,
            notesPosition = card.notesPosition
        )

        assertTrue(drewWhiteBackground)
        assertTrue(drewQrBitmap)
        assertNotNull(spec.noteRect)
        assertEquals(card.notes, spec.normalizedNote)
        assertTrue(spec.qrRect.bottom < spec.noteRect!!.top)
        // Verify no personal data is passed to or stored in layout spec
        assertFalse(spec.normalizedNote.contains(card.fullName))
        assertFalse(spec.normalizedNote.contains(card.primaryPhone))

        // Also verify no-note printing leaves noteRect null
        val noNoteSpec = QrPrintDocumentAdapter.drawCardOnCanvas(
            canvas = recordingCanvas,
            pageInfo = pageInfo,
            qrBitmap = qrBitmap,
            notes = "",
            notesPosition = NotesPosition.ABOVE_QR
        )
        assertNull(noNoteSpec.noteRect)
    }

    @Test
    fun `manifest disables backup and contains zero unnecessary permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appInfo = context.applicationInfo
        assertEquals(
            "android:allowBackup must be false for local privacy",
            0,
            appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP
        )

        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = packageInfo.requestedPermissions?.toSet() ?: emptySet()

        val forbiddenPermissions = setOf(
            android.Manifest.permission.CAMERA,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
            android.Manifest.permission.READ_CONTACTS,
            android.Manifest.permission.WRITE_CONTACTS,
            android.Manifest.permission.CALL_PHONE,
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
            android.Manifest.permission.POST_NOTIFICATIONS
        )

        val foundForbidden = requested.intersect(forbiddenPermissions)
        assertTrue(
            "Found forbidden permissions in merged manifest: $foundForbidden",
            foundForbidden.isEmpty()
        )
        assertTrue(
            "INTERNET permission is required for Firebase Auth & Cloudflare Worker",
            requested.contains(android.Manifest.permission.INTERNET)
        )
    }

    @Test
    fun `compose CUJ creates card with notes and displays QR without personal contact fields outside QR`() {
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
            composeTestRule.onNodeWithTag("create_card_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()

            // Trigger validation error when submitting empty form
            composeTestRule.onNodeWithTag("generate_qr_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("input_full_name").performScrollTo()
            composeTestRule.onNodeWithText("يرجى إدخال الاسم الكامل").assertIsDisplayed()
            composeTestRule.onNodeWithTag("input_primary_phone").performScrollTo()
            composeTestRule.onNodeWithText("يرجى إدخال رقم الهاتف الأساسي").assertIsDisplayed()

            // Fill Arabic name, Egyptian phone, optional note, and choose ABOVE_QR
            composeTestRule.onNodeWithTag("input_full_name").performScrollTo().performTextInput("عمر فاروق")
            composeTestRule.onNodeWithTag("input_primary_phone").performScrollTo().performTextInput("01012345678")
            composeTestRule.onNodeWithTag("input_notes").performScrollTo().performTextInput("متاح خلال ساعات العمل")
            composeTestRule.onNodeWithTag("notes_position_above").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("generate_qr_button").performScrollTo().performClick()

            composeTestRule.waitUntil(timeoutMillis = 5000) {
                composeTestRule
                    .onAllNodes(hasTestTag("qr_code_image"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeTestRule.waitForIdle()

            // Verify QR display screen shows ONLY the rendered QR card and action buttons,
            // and NEVER displays owner name or phone outside the QR!
            composeTestRule.onNodeWithTag("qr_code_image").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("عمر فاروق").assertDoesNotExist()
            composeTestRule.onNodeWithText("01012345678").assertDoesNotExist()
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
