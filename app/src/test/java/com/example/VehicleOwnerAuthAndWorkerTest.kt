package com.example

import android.app.Activity
import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCustomException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.auth.FirebaseVehicleAuthRepository
import com.example.auth.GoogleSignInErrorClassifier
import com.example.auth.GoogleSignInStage
import com.example.auth.VehicleAuthRepository
import com.example.auth.VehicleAuthResult
import com.example.auth.VehicleAuthenticatedUser
import com.example.auth.VehicleIdTokenResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuthException
import com.example.data.CardPreferencesDataSource
import com.example.data.VehiclePreferencesDataSource
import com.example.model.OwnerAccountStatus
import com.example.model.OwnerRegistrationResult
import com.example.model.PersonalCard
import com.example.model.VehicleAlertOption
import com.example.qr.VCardGenerator
import com.example.remote.OkHttpVehicleOwnerApiClient
import com.example.remote.VehicleOwnerApiClient
import com.example.remote.WorkerRegistrationParser
import com.example.repository.DataStorePersonalCardRepository
import com.example.repository.DataStoreVehicleCardRepository
import com.example.repository.DefaultVehicleOwnerSyncRepository
import com.example.ui.navigation.PersonalQrApp
import com.example.ui.theme.PersonalQrTheme
import com.example.viewmodel.OwnerRegistrationUiState
import com.example.viewmodel.PersonalQrViewModel
import com.example.viewmodel.VehicleViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VehicleOwnerAuthAndWorkerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeVehicleAuthRepository(
        override val isFirebaseConfigured: Boolean = true,
        initialUser: VehicleAuthenticatedUser? = null,
        var nextSignInResult: VehicleAuthResult = VehicleAuthResult.Cancelled,
        var nextTokenResult: VehicleIdTokenResult = VehicleIdTokenResult.NotSignedIn
    ) : VehicleAuthRepository {

        private val _currentUser = MutableStateFlow(initialUser)
        override val currentUser: StateFlow<VehicleAuthenticatedUser?> = _currentUser.asStateFlow()

        var signOutCalledCount: Int = 0
        var lastForceRefreshArg: Boolean? = null

        override suspend fun restoreSession(): VehicleAuthenticatedUser? {
            return _currentUser.value
        }

        override suspend fun signInWithGoogle(activity: Activity): VehicleAuthResult {
            val result = nextSignInResult
            if (result is VehicleAuthResult.Success) {
                _currentUser.value = result.user
            }
            return result
        }

        override suspend fun getIdToken(forceRefresh: Boolean): VehicleIdTokenResult {
            lastForceRefreshArg = forceRefresh
            return nextTokenResult
        }

        override suspend fun signOut() {
            signOutCalledCount++
            _currentUser.value = null
        }
    }

    private fun waitForCondition(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && !predicate()) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(15)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `configured Firebase Android from google-services initializes qr-vehicle-alerts and handles unauthenticated user safely`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val realAuthRepo = FirebaseVehicleAuthRepository(app)

            val options = FirebaseOptions.fromResource(app)
            assertNotNull(options)
            assertEquals("qr-vehicle-alerts", options?.projectId)
            assertEquals("1:838529315045:android:e6a13a924de699929d240c", options?.applicationId)

            val webClientResId = app.resources.getIdentifier(
                "default_web_client_id",
                "string",
                app.packageName
            )
            assertTrue(webClientResId != 0)
            assertEquals(
                "838529315045-3rggmg8220f7c7hf1lj05hld2hc2og6j.apps.googleusercontent.com",
                app.getString(webClientResId)
            )

            assertTrue(realAuthRepo.isFirebaseConfigured)
            assertNull(realAuthRepo.restoreSession())
            assertEquals(VehicleIdTokenResult.NotSignedIn, realAuthRepo.getIdToken())

            val vehicleVm = VehicleViewModel.Factory(app).create(VehicleViewModel::class.java)
            assertTrue(vehicleVm.uiState.value.isFirebaseConfigured)
            assertNull(vehicleVm.uiState.value.authUser)

            val personalFile = File(app.filesDir, "configured_ui_${UUID.randomUUID()}.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val personalRepo = DataStorePersonalCardRepository(
                    CardPreferencesDataSource(
                        PreferenceDataStoreFactory.create(scope = scope, produceFile = { personalFile })
                    )
                )
                val personalVm = PersonalQrViewModel(app, personalRepo)
                composeTestRule.setContent {
                    PersonalQrTheme {
                        PersonalQrApp(
                            viewModel = personalVm,
                            vehicleViewModel = vehicleVm
                        )
                    }
                }
                composeTestRule.waitForIdle()
                composeTestRule.onNodeWithTag("open_vehicle_alert_button").performScrollTo().performClick()
                composeTestRule.waitForIdle()
                composeTestRule.onNodeWithTag("firebase_unconfigured_banner").assertDoesNotExist()
                composeTestRule.onNodeWithTag("google_sign_in_button").performScrollTo().assertIsDisplayed()
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun `google sign-in success gets Firebase ID token calls Worker and parses 6 D1 alert options`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val vehicleFile = File(app.filesDir, "auth_ok_${UUID.randomUUID()}.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

            val expectedSampleJson = """
                {
                  "ok": true,
                  "owner": {
                    "firebase_uid": "uid_verified_123",
                    "account_status": "active",
                    "created_at": "2026-12-10T10:00:00Z"
                  },
                  "options": [
                    {"id": "opt-6", "owner_uid": "uid_verified_123", "title": "أخرى.", "is_enabled": 1, "is_custom": 0, "sort_order": 6, "is_deleted": 0},
                    {"id": "opt-1", "owner_uid": "uid_verified_123", "title": "السيارة تعيق المرور أو الخروج.", "is_enabled": 1, "is_custom": 0, "sort_order": 1, "is_deleted": 0},
                    {"id": "opt-3", "owner_uid": "uid_verified_123", "title": "السيارة تعرضت للضرر.", "is_enabled": 1, "is_custom": 0, "sort_order": 3, "is_deleted": 0},
                    {"id": "opt-2", "owner_uid": "uid_verified_123", "title": "السيارة مخالفة للمرور.", "is_enabled": 1, "is_custom": 0, "sort_order": 2, "is_deleted": 0},
                    {"id": "opt-5", "owner_uid": "uid_verified_123", "title": "باب أو نافذة السيارة مفتوح.", "is_enabled": 1, "is_custom": 0, "sort_order": 5, "is_deleted": 0},
                    {"id": "opt-4", "owner_uid": "uid_verified_123", "title": "أنوار السيارة تعمل.", "is_enabled": 1, "is_custom": 0, "sort_order": 4, "is_deleted": 0}
                  ]
                }
            """.trimIndent()

            var capturedAuthHeader: String? = null
            var capturedContentType: String? = null
            var capturedMethod: String? = null
            var capturedPath: String? = null
            var capturedBody: String? = null
            var workerCallCount = 0

            val interceptor = Interceptor { chain ->
                val req = chain.request()
                workerCallCount++
                capturedAuthHeader = req.header("Authorization")
                capturedContentType = req.header("Content-Type")
                capturedMethod = req.method
                capturedPath = req.url.encodedPath
                val sink = Buffer()
                req.body?.writeTo(sink)
                capturedBody = sink.readUtf8()

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(expectedSampleJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }

            val testClient = OkHttpClient.Builder().addInterceptor(interceptor).build()
            val apiClient = OkHttpVehicleOwnerApiClient(app, client = testClient)

            val user = VehicleAuthenticatedUser(uid = "uid_verified_123", email = "owner@example.com")
            val fakeAuth = FakeVehicleAuthRepository(
                isFirebaseConfigured = true,
                initialUser = null,
                nextSignInResult = VehicleAuthResult.Success(user),
                nextTokenResult = VehicleIdTokenResult.Success("firebase-jwt-sample-token")
            )
            val syncRepo = DefaultVehicleOwnerSyncRepository(fakeAuth, apiClient)

            try {
                val vehicleRepo = DataStoreVehicleCardRepository(
                    VehiclePreferencesDataSource(
                        PreferenceDataStoreFactory.create(scope = scope, produceFile = { vehicleFile })
                    )
                )
                val vm = VehicleViewModel(app, vehicleRepo, fakeAuth, syncRepo)
                val activity = Robolectric.buildActivity(Activity::class.java).get()

                vm.signInWithGoogle(activity)
                waitForCondition {
                    !vm.uiState.value.isAuthBusy &&
                        vm.uiState.value.ownerRegistrationState is OwnerRegistrationUiState.Ready
                }

                assertEquals("POST", capturedMethod)
                assertEquals("/api/v1/owner/register", capturedPath)
                assertEquals("Bearer firebase-jwt-sample-token", capturedAuthHeader)
                assertTrue(capturedContentType.orEmpty().startsWith("application/json"))
                assertEquals("{}", capturedBody)
                assertFalse("UID must NEVER be sent in request body", capturedBody.orEmpty().contains("uid_verified_123"))

                val ready = vm.uiState.value.ownerRegistrationState as OwnerRegistrationUiState.Ready
                assertEquals(OwnerAccountStatus.ACTIVE, ready.ownerAccount?.accountStatus)
                assertEquals(6, ready.alertOptions.size)
                assertEquals("السيارة تعيق المرور أو الخروج.", ready.alertOptions[0].title)
                assertEquals("أخرى.", ready.alertOptions[5].title)

                // Calling restoreOwnerSession again during active session must NOT duplicate Worker calls
                vm.restoreOwnerSession()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertEquals(1, workerCallCount)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun `google sign-in failure or cancellation never triggers Worker or modifies local storage`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val vehicleFile = File(app.filesDir, "auth_fail_${UUID.randomUUID()}.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

            var workerCalled = false
            val spyApi = object : VehicleOwnerApiClient {
                override suspend fun registerOwner(firebaseIdToken: String): OwnerRegistrationResult {
                    workerCalled = true
                    return OwnerRegistrationResult.ServerError(500, "unexpected")
                }

                override suspend fun checkHealth(): Boolean = false
            }

            val fakeAuth = FakeVehicleAuthRepository(
                isFirebaseConfigured = true,
                nextSignInResult = VehicleAuthResult.Error("فشل تسجيل الدخول")
            )
            val syncRepo = DefaultVehicleOwnerSyncRepository(fakeAuth, spyApi)

            try {
                val vehicleRepo = DataStoreVehicleCardRepository(
                    VehiclePreferencesDataSource(
                        PreferenceDataStoreFactory.create(scope = scope, produceFile = { vehicleFile })
                    )
                )
                val vm = VehicleViewModel(app, vehicleRepo, fakeAuth, syncRepo)
                val activity = Robolectric.buildActivity(Activity::class.java).get()

                vm.signInWithGoogle(activity)
                waitForCondition { !vm.uiState.value.isAuthBusy && vm.uiState.value.authErrorMessage != null }

                assertFalse(workerCalled)
                assertNull(vm.uiState.value.authUser)
                assertEquals(OwnerRegistrationUiState.Idle, vm.uiState.value.ownerRegistrationState)
                assertEquals("فشل تسجيل الدخول", vm.uiState.value.authErrorMessage)
                assertNull(vehicleRepo.savedVehicleCard.first())
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun `missing Firebase ID token keeps registration in Error and never creates local owner record`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val vehicleFile = File(app.filesDir, "missing_token_${UUID.randomUUID()}.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

            var workerCalled = false
            val spyApi = object : VehicleOwnerApiClient {
                override suspend fun registerOwner(firebaseIdToken: String): OwnerRegistrationResult {
                    workerCalled = true
                    return OwnerRegistrationResult.Success(com.example.model.VehicleOwnerRegistrationPayload())
                }

                override suspend fun checkHealth(): Boolean = true
            }

            val user = VehicleAuthenticatedUser(uid = "uid-no-token", email = "notoken@example.com")
            val fakeAuth = FakeVehicleAuthRepository(
                isFirebaseConfigured = true,
                initialUser = user,
                nextTokenResult = VehicleIdTokenResult.Error("رمز التحقق غير موجود")
            )
            val syncRepo = DefaultVehicleOwnerSyncRepository(fakeAuth, spyApi)

            try {
                val vehicleRepo = DataStoreVehicleCardRepository(
                    VehiclePreferencesDataSource(
                        PreferenceDataStoreFactory.create(scope = scope, produceFile = { vehicleFile })
                    )
                )
                val vm = VehicleViewModel(app, vehicleRepo, fakeAuth, syncRepo)
                vm.restoreOwnerSession()
                waitForCondition { vm.uiState.value.ownerRegistrationState is OwnerRegistrationUiState.Error }

                assertFalse(workerCalled)
                val err = vm.uiState.value.ownerRegistrationState as OwnerRegistrationUiState.Error
                assertEquals("رمز التحقق غير موجود", err.message)
                assertNull(vehicleRepo.savedVehicleCard.first())
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun `worker parser and ViewModel handle HTTP 401 403 500 and unconfirmed 200 without creating fake local data`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val vehicleFile = File(app.filesDir, "http_errors_${UUID.randomUUID()}.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

            // Direct parser assertions
            val r400 = WorkerRegistrationParser.parseHttpResponse(400, """{"error":"Missing Bearer token"}""")
            assertTrue(r400 is OwnerRegistrationResult.BadRequest)

            val r401 = WorkerRegistrationParser.parseHttpResponse(401, """{"error":"Invalid ID token"}""")
            assertTrue(r401 is OwnerRegistrationResult.Unauthorized)

            val r403 = WorkerRegistrationParser.parseHttpResponse(403, """{"error":"Owner account disabled"}""")
            assertTrue(r403 is OwnerRegistrationResult.AccountDisabled)

            val r500 = WorkerRegistrationParser.parseHttpResponse(500, """{"error":"D1 unavailable"}""")
            assertTrue(r500 is OwnerRegistrationResult.ServerError)

            val unconfirmed200 = WorkerRegistrationParser.parseHttpResponse(200, """{"ok": false, "error": "rejected"}""")
            assertTrue(unconfirmed200 is OwnerRegistrationResult.UnconfirmedResponse)

            val blank200 = WorkerRegistrationParser.parseHttpResponse(200, "<html>unexpected</html>")
            assertTrue(blank200 is OwnerRegistrationResult.UnconfirmedResponse)

            // Ensure disabled status inside HTTP 200 owner object cannot be treated as active Ready
            val disabled200 = WorkerRegistrationParser.parseHttpResponse(
                200,
                """{"ok": true, "owner": {"firebase_uid":"u1","account_status":"disabled"}, "options": []}"""
            )
            assertTrue(disabled200 is OwnerRegistrationResult.AccountDisabled)

            // Ensure ViewModel never fabricates local options or Ready state on 401 and 500
            var httpCodeToReturn = 401
            val interceptor = Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(httpCodeToReturn)
                    .message("Err")
                    .body("""{"error":"Server rejected"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            val apiClient = OkHttpVehicleOwnerApiClient(
                context = app,
                client = OkHttpClient.Builder().addInterceptor(interceptor).build()
            )
            val user = VehicleAuthenticatedUser(uid = "uid-err", email = "err@example.com")
            val fakeAuth = FakeVehicleAuthRepository(
                isFirebaseConfigured = true,
                initialUser = user,
                nextTokenResult = VehicleIdTokenResult.Success("token-123")
            )
            val syncRepo = DefaultVehicleOwnerSyncRepository(fakeAuth, apiClient)

            try {
                val vehicleRepo = DataStoreVehicleCardRepository(
                    VehiclePreferencesDataSource(
                        PreferenceDataStoreFactory.create(scope = scope, produceFile = { vehicleFile })
                    )
                )
                val vm = VehicleViewModel(app, vehicleRepo, fakeAuth, syncRepo)

                // Test HTTP 401
                httpCodeToReturn = 401
                vm.restoreOwnerSession()
                waitForCondition { vm.uiState.value.ownerRegistrationState is OwnerRegistrationUiState.Error }
                val state401 = vm.uiState.value.ownerRegistrationState as OwnerRegistrationUiState.Error
                assertTrue(state401.requiresReauth)
                assertTrue(fakeAuth.lastForceRefreshArg == true)
                assertNull(vehicleRepo.savedVehicleCard.first())

                // Test HTTP 500 on retry
                httpCodeToReturn = 500
                vm.retryOwnerRegistration()
                waitForCondition {
                    val st = vm.uiState.value.ownerRegistrationState
                    st is OwnerRegistrationUiState.Error && !st.requiresReauth
                }
                assertNull(vehicleRepo.savedVehicleCard.first())
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun `server empty options list does NOT create client-side defaults and Personal QR stays unaffected`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Application>()
            val personalFile = File(app.filesDir, "personal_untouched_${UUID.randomUUID()}.preferences_pb")
            val vehicleFile = File(app.filesDir, "vehicle_no_defaults_${UUID.randomUUID()}.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

            val apiClient = object : VehicleOwnerApiClient {
                override suspend fun registerOwner(firebaseIdToken: String): OwnerRegistrationResult {
                    return WorkerRegistrationParser.parseHttpResponse(
                        200,
                        """{"ok": true, "owner": {"firebase_uid": "u99", "account_status": "active"}, "options": []}"""
                    )
                }

                override suspend fun checkHealth(): Boolean = true
            }
            val user = VehicleAuthenticatedUser(uid = "u99", email = "u99@example.com")
            val fakeAuth = FakeVehicleAuthRepository(
                isFirebaseConfigured = true,
                initialUser = user,
                nextTokenResult = VehicleIdTokenResult.Success("tok-99")
            )
            val syncRepo = DefaultVehicleOwnerSyncRepository(fakeAuth, apiClient)

            try {
                val personalRepo = DataStorePersonalCardRepository(
                    CardPreferencesDataSource(
                        PreferenceDataStoreFactory.create(scope = scope, produceFile = { personalFile })
                    )
                )
                val personalCard = PersonalCard(fullName = "أحمد منصور", primaryPhone = "01055566677")
                personalRepo.saveCard(personalCard)

                val vehicleRepo = DataStoreVehicleCardRepository(
                    VehiclePreferencesDataSource(
                        PreferenceDataStoreFactory.create(scope = scope, produceFile = { vehicleFile })
                    )
                )
                val personalVm = PersonalQrViewModel(app, personalRepo)
                val vehicleVm = VehicleViewModel(app, vehicleRepo, fakeAuth, syncRepo)

                vehicleVm.restoreOwnerSession()
                waitForCondition { vehicleVm.uiState.value.ownerRegistrationState is OwnerRegistrationUiState.Ready }

                // App NEVER synthesizes client-side default options when server list is empty
                val ready = vehicleVm.uiState.value.ownerRegistrationState as OwnerRegistrationUiState.Ready
                assertEquals(emptyList<VehicleAlertOption>(), ready.alertOptions)

                // Sign out clears owner auth state without touching PersonalCard or VehicleCard
                vehicleVm.signOutOwner()
                waitForCondition { vehicleVm.uiState.value.authUser == null }
                assertEquals(1, fakeAuth.signOutCalledCount)
                assertEquals(OwnerRegistrationUiState.Idle, vehicleVm.uiState.value.ownerRegistrationState)

                val loadedPersonal = personalRepo.savedCard.first()
                assertNotNull(loadedPersonal)
                assertEquals("أحمد منصور", loadedPersonal?.fullName)
                assertTrue(VCardGenerator.generate(loadedPersonal!!).contains("FN:أحمد منصور"))

                composeTestRule.setContent {
                    PersonalQrTheme {
                        PersonalQrApp(
                            viewModel = personalVm,
                            vehicleViewModel = vehicleVm
                        )
                    }
                }
                composeTestRule.waitForIdle()
                composeTestRule.onNodeWithTag("saved_card_banner").performScrollTo().assertIsDisplayed()
                composeTestRule.onNodeWithText("أحمد منصور").assertIsDisplayed()
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun `error classifier distinguishes genuine user cancellation from Credential Manager and Firebase Auth failures`() {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // 1. Genuine user cancellation (blank or Play Services standard user-cancel message)
        assertEquals(
            VehicleAuthResult.Cancelled,
            GoogleSignInErrorClassifier.classifyCredentialException(
                app,
                GetCredentialCancellationException("activity is cancelled by the user.")
            )
        )
        assertEquals(
            VehicleAuthResult.Cancelled,
            GoogleSignInErrorClassifier.classifyCredentialException(
                app,
                GetCredentialCancellationException()
            )
        )

        // 2. Non-user cancellation inside GetCredentialCancellationException (e.g. Play Services status 16 / reauth error)
        val hiddenStatus16 = GoogleSignInErrorClassifier.classifyCredentialException(
            app,
            GetCredentialCancellationException("16: Account reauth failed.")
        )
        assertTrue(hiddenStatus16 is VehicleAuthResult.Error)
        hiddenStatus16 as VehicleAuthResult.Error
        assertEquals(GoogleSignInStage.CREDENTIAL_MANAGER, hiddenStatus16.stage)
        assertEquals("16", hiddenStatus16.errorCode)
        assertFalse(hiddenStatus16.message.contains("تم إلغاء"))
        assertFalse(hiddenStatus16.message.contains("reauth", ignoreCase = true))

        // 3. Other Credential Manager exceptions map to CREDENTIAL_MANAGER with distinct user-safe Arabic messages
        val noCred = GoogleSignInErrorClassifier.classifyCredentialException(
            app,
            NoCredentialException("16: Cannot find a matching credential.")
        ) as VehicleAuthResult.Error
        assertEquals(GoogleSignInStage.CREDENTIAL_MANAGER, noCred.stage)
        assertEquals("16", noCred.errorCode)
        assertEquals(app.getString(R.string.vehicle_auth_no_credential), noCred.message)

        val interrupted = GoogleSignInErrorClassifier.classifyCredentialException(
            app,
            GetCredentialInterruptedException("interrupted")
        ) as VehicleAuthResult.Error
        assertEquals(GoogleSignInStage.CREDENTIAL_MANAGER, interrupted.stage)
        assertEquals(app.getString(R.string.vehicle_auth_interrupted), interrupted.message)

        val providerCfg = GoogleSignInErrorClassifier.classifyCredentialException(
            app,
            GetCredentialProviderConfigurationException("missing provider")
        ) as VehicleAuthResult.Error
        assertEquals(GoogleSignInStage.CREDENTIAL_MANAGER, providerCfg.stage)
        assertEquals(app.getString(R.string.vehicle_auth_provider_config), providerCfg.message)

        val unsupported = GoogleSignInErrorClassifier.classifyCredentialException(
            app,
            GetCredentialUnsupportedException("unsupported")
        ) as VehicleAuthResult.Error
        assertEquals(GoogleSignInStage.CREDENTIAL_MANAGER, unsupported.stage)
        assertEquals(app.getString(R.string.vehicle_auth_unsupported), unsupported.message)

        val customEx = GoogleSignInErrorClassifier.classifyCredentialException(
            app,
            GetCredentialCustomException("custom.type", "10: Developer error")
        ) as VehicleAuthResult.Error
        assertEquals(GoogleSignInStage.CREDENTIAL_MANAGER, customEx.stage)
        assertEquals("10", customEx.errorCode)
        assertEquals(app.getString(R.string.vehicle_auth_google_failed), customEx.message)

        // 4. FirebaseAuthException maps strictly to FIREBASE_SIGN_IN stage with errorCode preserved for logs
        val firebaseAuthErr = GoogleSignInErrorClassifier.classifyFirebaseException(
            app,
            FirebaseAuthException("ERROR_INVALID_CREDENTIAL", "Sensitive technical detail")
        )
        assertEquals(GoogleSignInStage.FIREBASE_SIGN_IN, firebaseAuthErr.stage)
        assertEquals("ERROR_INVALID_CREDENTIAL", firebaseAuthErr.errorCode)
        assertEquals(app.getString(R.string.vehicle_auth_firebase_failed), firebaseAuthErr.message)
        assertFalse(firebaseAuthErr.message.contains("Sensitive"))

        val apiErr = GoogleSignInErrorClassifier.classifyFirebaseException(
            app,
            ApiException(Status(10, "DEVELOPER_ERROR"))
        )
        assertEquals(GoogleSignInStage.FIREBASE_SIGN_IN, apiErr.stage)
        assertEquals("10", apiErr.errorCode)
    }
}
