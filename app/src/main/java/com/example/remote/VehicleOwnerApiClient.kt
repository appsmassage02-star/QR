package com.example.remote

import android.content.Context
import android.util.Log
import com.example.R
import com.example.model.OwnerAccountStatus
import com.example.model.OwnerRegistrationResult
import com.example.model.VehicleAlertOption
import com.example.model.VehicleOwnerAccount
import com.example.model.VehicleOwnerRegistrationPayload
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

interface VehicleOwnerApiClient {
    suspend fun registerOwner(firebaseIdToken: String): OwnerRegistrationResult
    suspend fun checkHealth(): Boolean
}

object WorkerEndpoints {
    const val BASE_URL = "https://qr-vehicle-alerts-dev.appsmassage02.workers.dev"
    const val HEALTH_URL = "$BASE_URL/health"
    const val REGISTER_OWNER_URL = "$BASE_URL/api/v1/owner/register"
}

/**
 * Pure parser for Cloudflare Worker responses, usable in JVM unit tests without Android Context.
 */
object WorkerRegistrationParser {

    fun parseHttpResponse(
        httpCode: Int,
        rawBody: String,
        errorBadRequest: String = "رفض الخادم الطلب لعدم صحة البيانات أو الترويسة (400).",
        errorUnauthorized: String = "انتهت صلاحية جلسة التحقق أو أن رمز Firebase غير صالح (401). يرجى إعادة المحاولة.",
        errorForbidden: String = "الحساب معطّل أو غير مصرح له بإتمام التسجيل (403).",
        errorServer: (Int) -> String = { code -> "حدث خطأ مؤقت في خادم تنبيهات السيارة ($code)." },
        errorUnconfirmed: String = "استلم التطبيق استجابة غير مؤكدة من الخادم ولم يتم اعتماد التسجيل."
    ): OwnerRegistrationResult {
        val json = runCatching {
            val trimmed = rawBody.trim()
            if (trimmed.startsWith("{")) JSONObject(trimmed) else null
        }.getOrNull()

        val serverMessage = extractServerMessage(json)

        if (httpCode == 400) {
            return OwnerRegistrationResult.BadRequest(serverMessage ?: errorBadRequest)
        }
        if (httpCode == 401) {
            return OwnerRegistrationResult.Unauthorized(serverMessage ?: errorUnauthorized)
        }
        if (httpCode == 403) {
            return OwnerRegistrationResult.AccountDisabled(serverMessage ?: errorForbidden)
        }
        if (httpCode >= 500) {
            return OwnerRegistrationResult.ServerError(httpCode, errorServer(httpCode))
        }
        if (httpCode !in 200..299) {
            return OwnerRegistrationResult.ServerError(httpCode, errorServer(httpCode))
        }

        // Strict HTTP 200 verification: must contain valid JSON explicitly confirming success
        if (json == null) {
            return OwnerRegistrationResult.UnconfirmedResponse(errorUnconfirmed)
        }

        val hasExplicitFalseFlag =
            (json.has("ok") && !json.optBoolean("ok", false)) ||
                (json.has("success") && !json.optBoolean("success", false)) ||
                json.optString("status").equals("error", ignoreCase = true) ||
                json.optString("status").equals("failed", ignoreCase = true)

        val rawErrorField = if (json.has("error") && !json.isNull("error")) {
            when (val err = json.opt("error")) {
                null -> ""
                is String -> err.trim()
                is JSONObject -> err.optString("message").trim().ifEmpty { err.toString() }
                else -> err.toString().trim()
            }
        } else {
            ""
        }

        if (hasExplicitFalseFlag || rawErrorField.isNotEmpty()) {
            return OwnerRegistrationResult.UnconfirmedResponse(
                rawErrorField.ifEmpty { serverMessage ?: errorUnconfirmed }
            )
        }

        val dataObj = json.optJSONObject("data")
        val ownerObj = json.optJSONObject("owner") ?: dataObj?.optJSONObject("owner")
        val optionsArray = findOptionsArray(json, dataObj)

        val hasPositiveConfirmation =
            json.optBoolean("ok", false) ||
                json.optBoolean("success", false) ||
                json.optString("status").equals("ok", ignoreCase = true) ||
                json.optString("status").equals("success", ignoreCase = true) ||
                (ownerObj != null && optionsArray != null)

        if (!hasPositiveConfirmation) {
            return OwnerRegistrationResult.UnconfirmedResponse(errorUnconfirmed)
        }

        val ownerAccount = parseOwnerAccount(ownerObj, json, dataObj)
        if (ownerAccount?.accountStatus == OwnerAccountStatus.DISABLED) {
            return OwnerRegistrationResult.AccountDisabled(serverMessage ?: errorForbidden)
        }

        val parsedOptions = parseOptions(optionsArray)
        return OwnerRegistrationResult.Success(
            VehicleOwnerRegistrationPayload(
                owner = ownerAccount,
                alertOptions = parsedOptions,
                serverMessage = serverMessage
            )
        )
    }

    private fun extractServerMessage(json: JSONObject?): String? {
        if (json == null) return null
        val directMsg = json.optString("message").trim()
        if (directMsg.isNotEmpty()) return directMsg
        val errorVal = json.opt("error")
        if (errorVal is String && errorVal.isNotBlank()) return errorVal.trim()
        if (errorVal is JSONObject) {
            val nested = errorVal.optString("message").trim()
            if (nested.isNotEmpty()) return nested
        }
        return null
    }

    private fun findOptionsArray(root: JSONObject, dataObj: JSONObject?): JSONArray? {
        val candidateKeys = listOf("options", "alert_options", "alertOptions")
        for (key in candidateKeys) {
            root.optJSONArray(key)?.let { return it }
            dataObj?.optJSONArray(key)?.let { return it }
        }
        return null
    }

    private fun parseOwnerAccount(
        ownerObj: JSONObject?,
        root: JSONObject,
        dataObj: JSONObject?
    ): VehicleOwnerAccount? {
        val source = ownerObj ?: dataObj ?: root
        val uid = source.optString("firebase_uid").ifBlank {
            source.optString("uid").ifBlank { source.optString("owner_uid") }
        }
        val statusRaw = source.optString("account_status").ifBlank {
            source.optString("accountStatus").ifBlank {
                root.optString("account_status").ifBlank { root.optString("accountStatus") }
            }
        }
        if (ownerObj == null && uid.isBlank() && statusRaw.isBlank()) {
            return null
        }
        return VehicleOwnerAccount(
            uid = uid,
            accountStatus = OwnerAccountStatus.fromRaw(statusRaw),
            createdAt = source.optString("created_at"),
            updatedAt = source.optString("updated_at")
        )
    }

    private fun parseOptions(array: JSONArray?): List<VehicleAlertOption> {
        if (array == null) return emptyList()
        val parsed = mutableListOf<VehicleAlertOption>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val isDeleted = readBooleanLike(item, "is_deleted", "isDeleted", defaultValue = false)
            if (isDeleted) continue

            val id = item.optString("id").trim()
            val title = item.optString("title").trim()
            if (id.isEmpty() || title.isEmpty()) continue

            parsed += VehicleAlertOption(
                id = id,
                ownerUid = item.optString("owner_uid").ifBlank { item.optString("ownerUid") },
                title = title,
                isEnabled = readBooleanLike(item, "is_enabled", "isEnabled", defaultValue = true),
                isCustom = readBooleanLike(item, "is_custom", "isCustom", defaultValue = false),
                sortOrder = if (item.has("sort_order")) {
                    item.optInt("sort_order", i)
                } else {
                    item.optInt("sortOrder", i)
                }
            )
        }
        return parsed.sortedBy { it.sortOrder }
    }

    private fun readBooleanLike(
        obj: JSONObject,
        snakeKey: String,
        camelKey: String,
        defaultValue: Boolean
    ): Boolean {
        val key = when {
            obj.has(snakeKey) && !obj.isNull(snakeKey) -> snakeKey
            obj.has(camelKey) && !obj.isNull(camelKey) -> camelKey
            else -> return defaultValue
        }
        return when (val value = obj.opt(key)) {
            null -> defaultValue
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value.equals("true", ignoreCase = true) || value == "1"
            else -> defaultValue
        }
    }
}

class OkHttpVehicleOwnerApiClient(
    private val context: Context,
    private val baseUrl: String = WorkerEndpoints.BASE_URL,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) : VehicleOwnerApiClient {

    override suspend fun registerOwner(firebaseIdToken: String): OwnerRegistrationResult {
        val trimmedToken = firebaseIdToken.trim()
        if (trimmedToken.isEmpty()) {
            return OwnerRegistrationResult.Unauthorized(
                context.getString(R.string.vehicle_auth_token_missing)
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                // Intentionally empty JSON body: NEVER send firebase_uid from client.
                // Worker derives the owner UID strictly from the verified Bearer ID token.
                val requestBody = "{}".toRequestBody("application/json; charset=utf-8".toMediaType())
                val request = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/v1/owner/register")
                    .post(requestBody)
                    .header("Authorization", "Bearer $trimmedToken")
                    .header("Content-Type", "application/json")
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    WorkerRegistrationParser.parseHttpResponse(
                        httpCode = response.code,
                        rawBody = bodyString,
                        errorBadRequest = context.getString(R.string.vehicle_worker_error_400),
                        errorUnauthorized = context.getString(R.string.vehicle_worker_error_401),
                        errorForbidden = context.getString(R.string.vehicle_worker_error_403),
                        errorServer = { code -> context.getString(R.string.vehicle_worker_error_500, code) },
                        errorUnconfirmed = context.getString(R.string.vehicle_worker_error_unconfirmed)
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Worker network failure: ${e.javaClass.simpleName}")
                OwnerRegistrationResult.NetworkError(
                    context.getString(R.string.vehicle_worker_error_network)
                )
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected Worker request failure: ${e.javaClass.simpleName}")
                OwnerRegistrationResult.ServerError(
                    httpCode = 500,
                    message = context.getString(R.string.vehicle_worker_error_500, 500)
                )
            }
        }
    }

    override suspend fun checkHealth(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/health")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private companion object {
        private const val TAG = "VehicleWorkerApi"
    }
}
