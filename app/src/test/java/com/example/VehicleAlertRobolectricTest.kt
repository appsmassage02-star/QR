package com.example

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.CardPreferencesDataSource
import com.example.data.VehiclePreferencesDataSource
import com.example.model.PersonalCard
import com.example.model.VehicleCard
import com.example.model.VehicleLocalStatus
import com.example.repository.DataStorePersonalCardRepository
import com.example.repository.DataStoreVehicleCardRepository
import com.example.ui.navigation.PersonalQrApp
import com.example.ui.theme.PersonalQrTheme
import com.example.viewmodel.PersonalQrViewModel
import com.example.viewmodel.VehicleViewModel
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
class VehicleAlertRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `save and reload VehicleCard persists across DataStore reopen`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vehicleFile = File(context.filesDir, "vehicle_only_${UUID.randomUUID()}.preferences_pb")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ds1 = PreferenceDataStoreFactory.create(scope = scope1, produceFile = { vehicleFile })
        val repo1 = DataStoreVehicleCardRepository(VehiclePreferencesDataSource(ds1))

        val original = VehicleCard(
            localId = "veh-local-1001",
            carName = "سيارة العائلة",
            carType = "سيدان فضية",
            carColor = "فضي",
            isLocalPrepared = true,
            localStatus = VehicleLocalStatus.READY_LOCAL_ONLY
        )
        repo1.saveVehicleCard(original)
        scope1.cancel()

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val ds2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { vehicleFile })
            val repo2 = DataStoreVehicleCardRepository(VehiclePreferencesDataSource(ds2))
            val loaded = repo2.savedVehicleCard.first()

            assertNotNull(loaded)
            assertEquals("veh-local-1001", loaded?.localId)
            assertEquals("سيارة العائلة", loaded?.carName)
            assertEquals("سيدان فضية", loaded?.carType)
            assertEquals("فضي", loaded?.carColor)
            assertTrue(loaded?.isLocalPrepared == true)
            assertEquals(VehicleLocalStatus.READY_LOCAL_ONLY, loaded?.localStatus)
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun `deleting PersonalCard never deletes VehicleCard and deleting VehicleCard never affects PersonalCard`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val personalFile = File(context.filesDir, "personal_iso_${UUID.randomUUID()}.preferences_pb")
        val vehicleFile = File(context.filesDir, "vehicle_iso_${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val personalDs = PreferenceDataStoreFactory.create(scope = scope, produceFile = { personalFile })
            val vehicleDs = PreferenceDataStoreFactory.create(scope = scope, produceFile = { vehicleFile })

            val personalRepo = DataStorePersonalCardRepository(CardPreferencesDataSource(personalDs))
            val vehicleRepo = DataStoreVehicleCardRepository(VehiclePreferencesDataSource(vehicleDs))

            val personalCard = PersonalCard(
                fullName = "سعيد عبد الله",
                primaryPhone = "01022334455",
                city = "القاهرة"
            )
            val vehicleCard = VehicleCard(
                localId = "veh-iso-99",
                carName = "السيارة اليومية",
                carType = "SUV",
                carColor = "أبيض",
                isLocalPrepared = false
            )

            personalRepo.saveCard(personalCard)
            vehicleRepo.saveVehicleCard(vehicleCard)

            assertNotNull(personalRepo.savedCard.first())
            assertNotNull(vehicleRepo.savedVehicleCard.first())

            // Delete PersonalCard -> VehicleCard must remain untouched
            personalRepo.deleteCard()
            assertNull(personalRepo.savedCard.first())
            val vehicleAfterPersonalDelete = vehicleRepo.savedVehicleCard.first()
            assertNotNull(vehicleAfterPersonalDelete)
            assertEquals("veh-iso-99", vehicleAfterPersonalDelete?.localId)
            assertEquals("السيارة اليومية", vehicleAfterPersonalDelete?.carName)

            // Re-save PersonalCard, then delete VehicleCard -> PersonalCard must remain untouched
            personalRepo.saveCard(personalCard)
            vehicleRepo.deleteVehicleCard()
            assertNull(vehicleRepo.savedVehicleCard.first())
            val personalAfterVehicleDelete = personalRepo.savedCard.first()
            assertNotNull(personalAfterVehicleDelete)
            assertEquals("سعيد عبد الله", personalAfterVehicleDelete?.fullName)
            assertEquals("01022334455", personalAfterVehicleDelete?.primaryPhone)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `navigation between Home Personal Editor and Vehicle Alert screens works without interference`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val personalFile = File(app.filesDir, "nav_personal_${UUID.randomUUID()}.preferences_pb")
        val vehicleFile = File(app.filesDir, "nav_vehicle_${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val personalRepo = DataStorePersonalCardRepository(
                CardPreferencesDataSource(
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { personalFile })
                )
            )
            val vehicleRepo = DataStoreVehicleCardRepository(
                VehiclePreferencesDataSource(
                    PreferenceDataStoreFactory.create(scope = scope, produceFile = { vehicleFile })
                )
            )
            val personalViewModel = PersonalQrViewModel(app, personalRepo)
            val vehicleViewModel = VehicleViewModel(app, vehicleRepo)

            composeTestRule.setContent {
                PersonalQrTheme {
                    PersonalQrApp(
                        viewModel = personalViewModel,
                        vehicleViewModel = vehicleViewModel
                    )
                }
            }
            composeTestRule.waitForIdle()

            // Home shows both Personal QR and independent Vehicle Alert entry
            composeTestRule.onNodeWithText("QR الشخصي").assertIsDisplayed()
            composeTestRule.onNodeWithTag("vehicle_alert_entry_card").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("تنبيه السيارة").assertIsDisplayed()

            // Open Vehicle Home
            composeTestRule.onNodeWithTag("open_vehicle_alert_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("owner_account_card").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("vehicle_phase1_notice_banner").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("vehicle_setup_cta_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()

            // Fill Vehicle Setup and save + open illustrative QR screen
            composeTestRule.onNodeWithTag("input_vehicle_name").performScrollTo().performTextInput("سيارة العمل")
            composeTestRule.onNodeWithTag("input_vehicle_type").performScrollTo().performTextInput("سيدان")
            composeTestRule.onNodeWithTag("input_vehicle_color").performScrollTo().performTextInput("أزرق")
            composeTestRule.onNodeWithTag("vehicle_local_status_switch").performScrollTo().performClick()
            composeTestRule.onNodeWithTag("vehicle_save_and_preview_button").performScrollTo().performClick()

            composeTestRule.waitUntil(timeoutMillis = 5000) {
                composeTestRule
                    .onAllNodes(hasTestTag("vehicle_qr_placeholder"))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeTestRule.waitForIdle()

            // Verify illustrative Vehicle QR screen shows clear unavailability banner and NO live send CTA
            composeTestRule.onNodeWithTag("vehicle_qr_unavailable_banner").assertIsDisplayed()
            composeTestRule.onNodeWithTag("vehicle_qr_placeholder").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("إرسال تنبيه").assertDoesNotExist()

            // Navigate back to Vehicle Home, verify saved vehicle card is shown, then back to Main Home
            composeTestRule.onNodeWithTag("vehicle_qr_back_home_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("saved_vehicle_card").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("سيارة العمل").assertIsDisplayed()

            composeTestRule.onNodeWithTag("top_bar_back_button").performClick()
            composeTestRule.waitForIdle()

            // Verify existing Personal QR flow remains intact
            composeTestRule.onNodeWithTag("create_card_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("input_full_name").performScrollTo().assertIsDisplayed()
            assertFalse(personalViewModel.uiState.value.isLoaded && personalViewModel.uiState.value.savedCard != null)
        } finally {
            scope.cancel()
        }
    }
}
