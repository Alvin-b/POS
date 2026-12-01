package com.alvinb.counterpos.data.remote

import android.content.Context
import com.alvinb.counterpos.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

open class SupabaseHttpException(val statusCode: Int, message: String) : IOException(message)

open class SupabaseApiException(statusCode: Int, message: String) : SupabaseHttpException(statusCode, message)

class SupabaseUnauthorizedException(message: String) : SupabaseApiException(HttpURLConnection.HTTP_UNAUTHORIZED, message)

 data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String?
)

data class BusinessMembership(
    val shopId: String,
    val shopName: String,
    val role: String,
    val status: String,
    val employmentStatus: String = "active",
    val businessType: String = "big_club",
    val businessSize: String = "medium",
    val counterInventoryMode: String = "shared",
    val counterCount: Int = 1,
    val featureFlags: Set<String> = setOf("tables", "employee_management", "working_hours", "fifo_inventory", "sales_analytics"),
    val currency: String,
    val lowStockThreshold: Int,
    val subscriptionStatus: String = "trial",
    val trialEndsAt: String? = null,
    val subscriptionEndsAt: String? = null,
    val subscriptionPriceKsh: Int = 2500,
    val subscriptionPlanDays: Int = 30,
    val lastPaymentAt: String? = null,
    val lastPaymentReceipt: String? = null,
    val lastPaymentPhone: String? = null,
    val lastVerifiedEntitlementAt: Long = 0L,
    val ownerPhone: String? = null,
    val paymentLockActive: Boolean = false,
    val paymentLockAmountKsh: Int = 0,
    val paymentLockReason: String? = null,
    val paymentLockStartedAt: String? = null
)

data class AccountSnapshot(
    val userId: String,
    val email: String,
    val isPlatformAdmin: Boolean,
    val memberships: List<BusinessMembership>
)

data class AdminBusiness(
    val shopId: String,
    val shopName: String,
    val status: String,
    val businessType: String,
    val businessSize: String,
    val featureFlags: Set<String>,
    val ownerEmail: String,
    val memberCount: Long,
    val productCount: Long,
    val stockUnits: Long,
    val createdAt: String,
    val suspendedAt: String?,
    val closedAt: String?,
    val lifecycleReason: String?,
    val counterInventoryMode: String = "shared",
    val counterCount: Long = 1,
    val subscriptionStatus: String = "unknown",
    val trialEndsAt: String? = null,
    val subscriptionEndsAt: String? = null,
    val subscriptionPriceKsh: Int = 2500,
    val subscriptionPlanDays: Int = 30,
    val lastPaymentAt: String? = null,
    val lastPaymentReceipt: String? = null,
    val lastPaymentPhone: String? = null,
    val customBillingNote: String? = null,
    val paymentLockActive: Boolean = false,
    val paymentLockAmountKsh: Int = 0,
    val paymentLockReason: String? = null,
    val paymentLockStartedAt: String? = null,
    val ownerPhone: String? = null
)

data class DarajaStkResponse(
    val success: Boolean,
    val checkoutRequestId: String?,
    val merchantRequestId: String?,
    val customerMessage: String?,
    val error: String? = null
)

data class DarajaPaymentStatusResponse(
    val success: Boolean,
    val paymentStatus: String,
    val checkoutRequestId: String?,
    val resultCode: Int?,
    val message: String?,
    val error: String? = null
)

data class SubscriptionStatusResult(
    val shopId: String,
    val shopName: String,
    val status: String,
    val isEntitled: Boolean,
    val daysLeft: Int,
    val trialEndsAt: String?,
    val subscriptionEndsAt: String?,
    val subscriptionPriceKsh: Int,
    val subscriptionPlanDays: Int,
    val lastPaymentAt: String?,
    val lastPaymentReceipt: String?,
    val latestCheckoutRequestId: String?,
    val latestPaymentStatus: String?,
    val paymentLockActive: Boolean = false,
    val paymentLockAmountKsh: Int = 0,
    val paymentLockReason: String? = null
)

data class PlatformBillingSettings(
    val trialDurationDays: Int = 14,
    val subscriptionPriceKsh: Int = 2500,
    val updatedAt: String? = null
)

private fun JSONObject.optNullableString(name: String): String? {
    if (!has(name) || isNull(name)) return null
    return optString(name).trim().takeUnless {
        it.isEmpty() || it.equals("null", ignoreCase = true) || it.equals("undefined", ignoreCase = true)
    }
}

data class AdminAuditEvent(
    val action: String,
    val entityType: String,
    val actorUserId: String?,
    val metadata: String,
    val createdAt: String
)

data class ServiceCounter(
    val id: String,
    val name: String,
    val active: Boolean = true
)

data class CounterReportRow(
    val counterId: String?,
    val counterName: String,
    val saleCount: Long,
    val units: Long,
    val revenueKsh: Long
)

data class AccessPassRedemption(
    val session: AuthSession,
    val businessId: String?,
    val station: String? = null,
    val stationName: String? = null
)

private enum class RefreshOutcome { REFRESHED, INVALID_REFRESH_TOKEN, RETRYABLE_FAILURE }

internal fun shouldClearSessionForRefreshFailure(statusCode: Int, message: String): Boolean {
    if (statusCode !in 400..401) return false
    val normalized = message.lowercase()
    return normalized.contains("refresh") && listOf(
        "invalid", "expired", "not found", "not_found", "already used", "already_used", "revoked", "invalid_grant"
    ).any(normalized::contains)
}

internal fun shouldFallbackFromApplyPosOperation(error: Throwable): Boolean {
    if (error !is SupabaseApiException) return false
    if (error is SupabaseUnauthorizedException) return false
    if (error.statusCode == HttpURLConnection.HTTP_NOT_FOUND || error.statusCode == 300) return true
    val msg = error.message.orEmpty().lowercase()
    return msg.contains("could not find the function") ||
        msg.contains("pgrst202") ||
        (msg.contains("apply_pos_operation") && msg.contains("not found"))
}

class SupabaseRestClient(context: Context) {
    private val sessionStore = EncryptedSessionStore(context)
    private val installationId = sessionStore.installationId()
    private val refreshMutex = Mutex()
    private val signedPhotoUrlCache = ConcurrentHashMap<String, String>()
    private val httpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val darajaHttpClient = httpClient.newBuilder()
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    @Volatile private var session: AuthSession? = loadSession()
    @Volatile var onAccessTokenUpdated: ((String) -> Unit)? = null

    val hasSession: Boolean
        get() = session != null

    val currentUserId: String?
        get() = session?.userId

    /** Returns the cached local session with zero network calls. */
    fun cachedAuthSession(): AuthSession? =
        session ?: loadSession()?.also { session = it }

    /** Token used only to authenticate the Realtime channel for the active tenant. */
    fun currentAccessToken(): String? = session?.accessToken

    fun saveButcheryDeviceShopId(shopId: String?) = sessionStore.saveButcheryDeviceShopId(shopId)

    fun isButcheryDeviceShop(shopId: String): Boolean =
        shopId.isNotBlank() && sessionStore.getButcheryDeviceShopId().equals(shopId, ignoreCase = true)

    suspend fun signIn(email: String, password: String): AuthSession =
        authenticate("password", email, password)

    suspend fun establishSessionFromTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String?
    ): AuthSession = withContext(Dispatchers.IO) {
        val created = AuthSession(accessToken, refreshToken, userId, email)
        saveSession(created)
        created
    }

    suspend fun redeemSuperadminToken(token: String): AuthSession = withContext(Dispatchers.IO) {
        val cleanToken = token.trim()
        require(cleanToken.isNotBlank()) { "Enter the current Superadmin token." }
        val json = parseObject(request("/functions/v1/redeem-superadmin-token", "POST", JSONObject().put("token", cleanToken).toString(), false))
        val accessToken = json.optString("access_token").takeIf(String::isNotBlank)
            ?: throw IOException(json.optString("error", "Invalid or expired Superadmin token"))
        val refreshToken = json.optString("refresh_token").takeIf(String::isNotBlank)
            ?: throw IOException("Superadmin token response did not include a refresh session")
        val user = json.optJSONObject("user")
        val created = AuthSession(accessToken, refreshToken, user?.optString("id").orEmpty(), user?.optString("email").takeIf { !it.isNullOrBlank() })
        saveSession(created)
        sessionStore.saveSuperadminToken(cleanToken)
        created
    }

    suspend fun redeemAccessPass(passkey: String): AccessPassRedemption = withContext(Dispatchers.IO) {
        val rawResponse = try {
            request("/functions/v1/redeem-access-pass", "POST", JSONObject().put("passkey", passkey.trim()).toString(), false)
        } catch (e: SupabaseApiException) {
            val rawMessage = e.message.orEmpty()
            val friendly = when {
                rawMessage.equals("passkey_not_found", ignoreCase = true) ||
                    rawMessage.equals("invalid_passkey", ignoreCase = true) ||
                    rawMessage.equals("passkey_invalid", ignoreCase = true) ->
                    "Passkey not recognized or already redeemed. Ask the business owner for a new passkey."
                rawMessage.equals("passkey_expired", ignoreCase = true) ||
                    rawMessage.equals("passkey_expired_or_used", ignoreCase = true) ||
                    rawMessage.equals("invalid_or_expired_passkey", ignoreCase = true) ->
                    "This passkey has expired or was already used. Ask the business owner to generate a new passkey."
                rawMessage.equals("employee_inactive", ignoreCase = true) ->
                    "This employee enrollment is inactive. Ask the business owner to enable it and generate a new passkey."
                rawMessage.equals("employee_recovery_in_progress", ignoreCase = true) ->
                    "This employee is already recovering access on another device. Wait a few minutes or ask the owner to create a fresh code."
                rawMessage.equals("business_not_active", ignoreCase = true) ->
                    "This business is not active. Ask the administrator to reopen it before enrolling employees."
                rawMessage.equals("employee_identity_not_found", ignoreCase = true) ->
                    "The employee account could not be found. Ask the owner to issue a fresh recovery code."
                rawMessage.equals("could_not_rotate_employee_credential", ignoreCase = true) ||
                    rawMessage.equals("could_not_create_employee_session", ignoreCase = true) ||
                    rawMessage.equals("could_not_finalize_employee_recovery", ignoreCase = true) ->
                    "Employee recovery did not finish. Ask the owner to issue a fresh recovery code."
                rawMessage.equals("could_not_redeem_passkey", ignoreCase = true) ->
                    "The passkey service could not attach this employee to the business. Deploy the current enrollment functions and try a new passkey."
                else -> rawMessage.ifBlank { "Invalid passkey" }
            }
            throw IOException(friendly, e)
        }
        val json = parseObject(rawResponse)
        val email = json.optString("email").takeIf(String::isNotBlank)
            ?: throw IOException(
                when (val err = json.optString("error")) {
                    "passkey_not_found", "invalid_passkey", "passkey_invalid" -> "Passkey not recognized or already redeemed. Ask the business owner to generate a new one."
                    "passkey_expired", "passkey_expired_or_used", "invalid_or_expired_passkey" -> "This passkey has expired or was already used. Ask the business owner to generate a new one."
                    "employee_inactive" -> "This employee enrollment is inactive. Ask the business owner to enable it and generate a new passkey."
                    "employee_recovery_in_progress" -> "This employee is already recovering access on another device. Wait a few minutes or ask the owner to create a fresh code."
                    "business_not_active" -> "This business is not active. Ask the administrator to reopen it before enrolling employees."
                    "could_not_redeem_passkey" -> "The passkey service could not attach this employee to the business. Deploy the current enrollment functions and try a new passkey."
                    else -> err.ifBlank { "Invalid passkey" }
                }
            )
        val shopId = json.optString("business_id").ifBlank { json.optString("shop_id") }.takeIf(String::isNotBlank)
        val station = json.optNullableString("station")
            ?: json.optNullableString("station_type")
            ?: json.optNullableString("device_station")
        val stationName = json.optNullableString("station_name")
            ?: json.optNullableString("butchery_name")
        val accessToken = json.optString("access_token").takeIf(String::isNotBlank)
        val refreshToken = json.optString("refresh_token").takeIf(String::isNotBlank)
        if (accessToken != null && refreshToken != null) {
            val recoveredSession = AuthSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = json.optString("user_id"),
                email = email
            )
            if (recoveredSession.userId.isBlank()) throw IOException("Recovery response did not include the existing employee ID.")
            saveSession(recoveredSession)
            return@withContext AccessPassRedemption(recoveredSession, shopId, station, stationName)
        }
        AccessPassRedemption(
            session = authenticate("password", email, json.optString("password")),
            businessId = shopId,
            station = station,
            stationName = stationName
        )
    }

    suspend fun createAccessPass(shopId: String, role: String, station: String? = null): JSONObject =
        parseObject(
            request(
                "/functions/v1/create-access-pass",
                "POST",
                JSONObject()
                    .put("shop_id", shopId)
                    .put("role", role)
                    .putNullable("station", station?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() })
                    .toString(),
                true
            )
        )

    private fun normalizeChallengeToken(raw: String): String =
        com.alvinb.counterpos.data.normalizeAccessChallengeToken(raw)

    suspend fun createAccessChallenge(): JSONObject = parseObject(withNetworkRetry {
        request(
            "/functions/v1/create-access-challenge",
            "POST",
            JSONObject().put("device_id", installationId).toString(),
            false
        )
    })

    suspend fun pollAccessChallenge(token: String): JSONObject = parseObject(withNetworkRetry {
        request(
            "/functions/v1/poll-access-challenge",
            "POST",
            JSONObject()
                .put("token", normalizeChallengeToken(token))
                .put("device_id", installationId)
                .toString(),
            false
        )
    })

    suspend fun approveAccessChallenge(
        token: String,
        shopId: String,
        role: String,
        station: String? = null,
        stationName: String? = null
    ): JSONObject {
        val cleanToken = normalizeChallengeToken(token)
        val cleanStation = station?.trim()?.takeIf { it.isNotEmpty() }
        val cleanStationName = stationName?.trim()?.takeIf { it.isNotEmpty() }
        val fullPayload = JSONObject()
            .put("token", cleanToken)
            .put("shop_id", shopId)
            .put("role", role)
            .apply {
                if (cleanStation != null) put("station", cleanStation)
                if (cleanStationName != null) put("station_name", cleanStationName)
            }
        return try {
            parseObject(request("/functions/v1/approve-access-challenge", "POST", fullPayload.toString(), true))
        } catch (error: SupabaseApiException) {
            val msg = error.message.orEmpty().lowercase()
            val shouldFallbackLegacy = (error.statusCode == HttpURLConnection.HTTP_BAD_REQUEST || error.statusCode == 422) &&
                (cleanStation != null || cleanStationName != null) &&
                !msg.contains("expired") &&
                !msg.contains("used") &&
                !msg.contains("not_found") &&
                !msg.contains("not found") &&
                !msg.contains("forbidden") &&
                !msg.contains("unauthorized") &&
                !msg.contains("invalid_qr_approval_request")
            if (!shouldFallbackLegacy) throw error
            val minimalPayload = JSONObject()
                .put("token", cleanToken)
                .put("shop_id", shopId)
                .put("role", role)
            parseObject(request("/functions/v1/approve-access-challenge", "POST", minimalPayload.toString(), true))
        }
    }

    suspend fun listShopMembers(shopId: String): JSONArray =
        rpcArray("admin_list_shop_members", JSONObject().put("_shop", shopId))

    suspend fun createEmployeeRecoveryPass(shopId: String, userId: String): JSONObject {
        return try {
            parseObject(request(
                "/functions/v1/create-employee-recovery-pass",
                "POST",
                JSONObject().put("shop_id", shopId).put("user_id", userId).toString(),
                true
            ))
        } catch (e: Exception) {
            if (isMissingEdgeFunction(e)) {
                // When Edge Function /create-employee-recovery-pass is not deployed on Supabase,
                // seamlessly fall back to issuing a cashier/waiter access pass for this business.
                try {
                    val pass = createAccessPass(shopId, "cashier")
                    val passkey = pass.optString("passkey").trim()
                    require(passkey.isNotBlank()) { "The staff pass service returned an empty passkey." }
                    JSONObject()
                        .put("passkey", passkey)
                        .put("qr_payload", pass.optString("qr_payload").ifBlank { "CPX1.$passkey" })
                        .put("expires_in_minutes", pass.optInt("expires_in_minutes", 20).coerceAtLeast(1))
                } catch (fallbackError: Exception) {
                    if (isMissingEdgeFunction(fallbackError)) {
                        throw IOException(
                            "Staff re-enrollment is not enabled on this backend yet. Deploy the create-access-pass and create-employee-recovery-pass functions, then try again.",
                            fallbackError
                        )
                    }
                    throw fallbackError
                }
            } else {
                throw e
            }
        }
    }

    private fun isMissingEdgeFunction(error: Throwable): Boolean {
        val messages = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .toList()
        return error is SupabaseApiException && error.statusCode == 404 ||
            messages.any { message ->
                message.contains("requested function was not found", ignoreCase = true) ||
                    message.contains("function was not found", ignoreCase = true) ||
                    message.contains("edge function not found", ignoreCase = true) ||
                    message.contains("function_not_found", ignoreCase = true)
            }
    }

    suspend fun setEmployeeDisplayName(shopId: String, userId: String, displayName: String): JSONObject =
        rpcVoid("set_employee_display_name", JSONObject()
            .put("_shop", shopId)
            .put("_user", userId)
            .put("_display_name", displayName.trim()))

    suspend fun setEmployeeStatus(shopId: String, userId: String, status: String, reason: String?): JSONObject =
        rpcVoid("set_employee_status", JSONObject().put("_shop", shopId).put("_user", userId).put("_status", status).putNullable("_reason", reason))

    suspend fun setEmployeeRole(shopId: String, userId: String, role: String): JSONObject =
        rpcVoid("set_employee_role", JSONObject().put("_shop", shopId).put("_user", userId).put("_role", role))

    suspend fun removeEmployeeAccess(shopId: String, userId: String, reason: String?): JSONObject =
        rpcVoid("remove_employee_access", JSONObject().put("_shop", shopId).put("_user", userId).putNullable("_reason", reason))

    suspend fun updateShopName(shopId: String, name: String): JSONObject =
        rpcVoid("update_shop_name", JSONObject().put("_shop", shopId).put("_name", name))

    suspend fun setEmployeeWorkingHours(shopId: String, userId: String, weekday: Int, start: String, end: String, enabled: Boolean): JSONObject =
        rpcVoid("set_employee_working_hours", JSONObject().put("_shop", shopId).put("_user", userId).put("_weekday", weekday).put("_start", start).put("_end", end).put("_enabled", enabled))

    suspend fun clearEmployeeSchedule(shopId: String, userId: String): JSONObject =
        rpcVoid("clear_employee_schedule", JSONObject().put("_shop", shopId).put("_user", userId))

    suspend fun getBusinessHours(shopId: String): JSONObject =
        rpcObject("get_business_hours", JSONObject().put("_shop", shopId))

    suspend fun setBusinessHours(shopId: String, enabled: Boolean, days: JSONArray): JSONObject =
        rpcObject("set_business_hours", JSONObject().put("_shop", shopId).put("_enabled", enabled).put("_days", days))

    suspend fun canSellForShop(shopId: String): Boolean =
        rpcBoolean("can_sell_for_shop", JSONObject().put("_shop", shopId))

    suspend fun signUp(email: String, password: String): AuthSession? = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("email", email.trim()).put("password", password)
        val response = requestRaw(
            path = "/auth/v1/signup",
            method = "POST",
            body = payload.toString(),
            authenticated = false
        )
        val json = parseObject(response.body)
        val accessToken = json.optString("access_token").takeIf(String::isNotBlank)
        val refreshToken = json.optString("refresh_token").takeIf(String::isNotBlank)
        val user = json.optJSONObject("user")
        if (accessToken == null || refreshToken == null || user == null) {
            // Supabase commonly requires email confirmation and returns a user
            // without a session. The caller can show the confirmation notice.
            return@withContext null
        }
        val created = AuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            userId = user.optString("id"),
            email = user.optString("email").takeIf(String::isNotBlank)
        )
        saveSession(created)
        created
    }

    suspend fun restoreSession(): AuthSession? = withContext(Dispatchers.IO) {
        val existing = session ?: loadSession() ?: return@withContext null
        session = existing
        try {
            request("/auth/v1/user", "GET", null, true)
        } catch (_: SupabaseUnauthorizedException) {
            // Preserve whatever session remains so offline POS operation continues.
            return@withContext session ?: existing
        } catch (_: IOException) {
            // Keep the encrypted session for offline startup. The repository
            // can use its cached account/inventory snapshot and retry later.
            return@withContext session ?: existing
        } catch (_: Exception) {
            return@withContext session ?: existing
        }
        session ?: existing
    }

    /** Silently refreshes the current access token in the background if possible. Never throws. */
    suspend fun silentRefreshIfNeeded(): Boolean = withContext(Dispatchers.IO) {
        val current = session ?: return@withContext false
        try {
            val outcome = refreshSession(current.accessToken, current.userId)
            outcome == RefreshOutcome.REFRESHED
        } catch (_: Exception) {
            false
        }
    }

    fun clearSession() {
        session = null
        sessionStore.clear()
    }

    suspend fun account(): AccountSnapshot {
        val json = rpcObject("my_account", JSONObject())
        val memberships = buildList {
            val rows = json.optJSONArray("memberships") ?: JSONArray()
            for (index in 0 until rows.length()) {
                rows.optJSONObject(index)?.let { row ->
                    val bType = row.optString("business_type", "big_club").trim()
                    val isClub = bType.equals("big_club", ignoreCase = true) || bType.equals("club", ignoreCase = true)
                    val isLiquor = bType.equals("counter_seller", ignoreCase = true) || bType.equals("liquor_store", ignoreCase = true)
                    val counterCount = if (isLiquor) 1 else if (isClub) row.optInt("counter_count", 1).coerceAtLeast(1) else 1
                    val defaultFlags = if (isLiquor) {
                        setOf("employee_management", "fifo_inventory")
                    } else {
                        setOf("tables", "employee_management", "working_hours", "fifo_inventory", "sales_analytics")
                    }
                    val rawFlags = row.optJSONObject("feature_flags")?.keys()?.asSequence()?.filter { key ->
                        row.optJSONObject("feature_flags")?.optBoolean(key, false) == true
                    }?.toSet()
                    val resolvedFlags = rawFlags ?: defaultFlags
                    add(
                        BusinessMembership(
                            shopId = row.optString("shop_id"),
                            shopName = row.optString("shop_name"),
                            role = row.optString("role"),
                            status = row.optString("status").ifBlank { "active" },
                            employmentStatus = row.optString("employment_status").ifBlank { "active" },
                            businessType = bType,
                            businessSize = row.optString("business_size", "medium"),
                            counterInventoryMode = row.optString("counter_inventory_mode", "shared"),
                            counterCount = counterCount,
                            featureFlags = resolvedFlags,
                            currency = row.optString("currency", "KES"),
                            lowStockThreshold = row.optInt("low_stock_threshold", 5),
                            subscriptionStatus = row.optString("subscription_status", "trial"),
                            trialEndsAt = row.optNullableString("trial_ends_at"),
                            subscriptionEndsAt = row.optNullableString("subscription_ends_at"),
                            subscriptionPriceKsh = row.optInt("subscription_price_ksh", 2500).let { if (it <= 0) 2500 else it },
                            subscriptionPlanDays = row.optInt("subscription_plan_days", 30).let { if (it <= 0) 30 else it },
                            lastPaymentAt = row.optNullableString("last_payment_at"),
                            lastPaymentReceipt = row.optNullableString("last_payment_receipt"),
                            lastPaymentPhone = row.optNullableString("last_payment_phone"),
                            lastVerifiedEntitlementAt = System.currentTimeMillis(),
                            ownerPhone = row.optNullableString("owner_phone"),
                            paymentLockActive = row.optBoolean("payment_lock_active", false),
                            paymentLockAmountKsh = row.optInt("payment_lock_amount_ksh", 0),
                            paymentLockReason = row.optNullableString("payment_lock_reason"),
                            paymentLockStartedAt = row.optNullableString("payment_lock_started_at")
                        )
                    )
                }
            }
        }
        return AccountSnapshot(
            userId = json.optString("user_id"),
            email = json.optString("email"),
            isPlatformAdmin = json.optBoolean("is_platform_admin"),
            memberships = memberships
        )
    }

    suspend fun createShop(name: String): JSONObject =
        rpcObject("create_shop", JSONObject().put("_name", name.trim()))

    suspend fun createOwnerBusinessProfile(
        name: String,
        businessType: String,
        businessSize: String,
        inventoryMode: String,
        counterCount: Int
    ): JSONObject = rpcObject(
        "create_owner_business_profile",
        JSONObject()
            .put("_name", name.trim())
            .put("_business_type", businessType)
            .put("_business_size", businessSize)
            .put("_counter_inventory_mode", inventoryMode)
            .put("_counter_count", counterCount)
    )

    suspend fun setOwnerBusinessPhone(shopId: String, phone: String): JSONObject = rpcObject(
        "set_owner_business_phone",
        JSONObject().put("_shop_id", shopId).put("_phone", phone)
    )

    suspend fun patchShopProfile(
        shopId: String,
        businessType: String,
        businessSize: String,
        inventoryMode: String,
        counterCount: Int
    ): JSONObject = withContext(Dispatchers.IO) {
        val flags = if (businessType == "big_club") {
            JSONObject()
                .put("tables", true)
                .put("employee_management", true)
                .put("working_hours", true)
                .put("fifo_inventory", true)
                .put("sales_analytics", true)
        } else {
            JSONObject()
                .put("tables", false)
                .put("employee_management", true)
                .put("working_hours", false)
                .put("fifo_inventory", true)
                .put("sales_analytics", false)
        }
        patch(
            "shops?id=eq.$shopId",
            JSONObject()
                .put("business_type", businessType)
                .put("business_size", businessSize)
                .put("counter_inventory_mode", inventoryMode)
                .put("counter_count", counterCount)
                .put("feature_flags", flags)
        )
    }

    suspend fun products(shopId: String): JSONArray {
        val rows = query(
            "products?select=*&shop_id=eq.$shopId&or=(archived.is.null,archived.eq.false)&order=name.asc"
        )
        val rowsToSign = mutableListOf<Pair<JSONObject, String>>()
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            if (row.optString("photo_url").isBlank()) {
                val path = row.optString("photo_path").trim().trimStart('/').takeIf(String::isNotBlank)
                if (path != null) {
                    val cached = signedPhotoUrlCache[path]
                    if (cached != null) {
                        row.put("photo_url", cached)
                    } else {
                        rowsToSign += row to path
                    }
                }
            }
        }
        if (rowsToSign.isNotEmpty()) {
            coroutineScope {
                rowsToSign.map { (row, path) ->
                    async {
                        runCatching { signedProductPhotoUrl(path) }
                            .getOrNull()
                            ?.let { url ->
                                signedPhotoUrlCache[path] = url
                                row.put("photo_url", url)
                            }
                    }
                }.awaitAll()
            }
        }
        return rows
    }

    suspend fun catalog(): JSONArray = query("catalog_items?select=*&order=name.asc")

    suspend fun uploadProductPhoto(
        productId: String,
        shopId: String,
        productCode: String,
        bytes: ByteArray,
        contentType: String,
        extension: String
    ): String = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty()) { "The selected photo is empty." }
        val safeCode = productCode.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64).ifBlank { "product" }
        val objectPath = "$shopId/${safeCode}_${UUID.randomUUID()}.$extension"
        requestBinary(
            "/storage/v1/object/product-photos/$objectPath",
            "POST",
            bytes,
            contentType,
            mapOf("x-upsert" to "true")
        )
        patch(
            "products?id=eq.$productId",
            JSONObject().put("photo_path", objectPath).put("photo_url", JSONObject.NULL)
        )
        objectPath
    }

    suspend fun signedProductPhotoUrl(objectPath: String): String? = withContext(Dispatchers.IO) {
        val path = objectPath.trim().trimStart('/')
        if (path.isBlank()) return@withContext null
        signedPhotoUrlCache[path]?.let { return@withContext it }
        val response = request(
            "/storage/v1/object/sign/product-photos",
            "POST",
            JSONObject().put("expiresIn", 604800).put("paths", org.json.JSONArray().put(path)).toString(),
            true
        )
        val rows = parseArray(response)
        val signed = rows.optJSONObject(0)?.optString("signedURL").orEmpty()
        signed.takeIf(String::isNotBlank)
            ?.let { if (it.startsWith("http")) it else baseUrl + "/storage/v1" + it }
            ?.also { signedPhotoUrlCache[path] = it }
    }


    suspend fun sales(shopId: String): JSONArray = query(
        "sales?select=*&shop_id=eq.$shopId&order=created_at.desc&limit=1000"
    )

    suspend fun butcheryConfig(shopId: String): JSONObject? =
        query("butchery_config?select=*&shop_id=eq.$shopId&limit=1").optJSONObject(0)

    suspend fun butcheryCuts(shopId: String): JSONArray {
        val rows = query("butchery_cuts?select=*&shop_id=eq.$shopId&order=sort_order.asc,name.asc")
        val rowsToSign = mutableListOf<Pair<JSONObject, String>>()
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val path = row.optNullableString("photo_path")?.trim()?.trimStart('/')
            if (path != null) {
                val cached = signedPhotoUrlCache[path]
                if (cached != null) {
                    row.put("photo_url", cached)
                } else {
                    rowsToSign += row to path
                }
            }
        }
        if (rowsToSign.isNotEmpty()) {
            coroutineScope {
                rowsToSign.map { (row, path) ->
                    async {
                        runCatching { signedProductPhotoUrl(path) }
                            .getOrNull()
                            ?.let { url ->
                                signedPhotoUrlCache[path] = url
                                row.put("photo_url", url)
                            }
                    }
                }.awaitAll()
            }
        }
        return rows
    }

    suspend fun uploadButcheryCutPhoto(
        shopId: String,
        cutId: String,
        bytes: ByteArray,
        contentType: String,
        extension: String
    ): String = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty()) { "The selected photo is empty." }
        val safeCutId = cutId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            .take(64).ifBlank { "meat" }
        val objectPath = "$shopId/butchery/${safeCutId}_${UUID.randomUUID()}.$extension"
        requestBinary(
            "/storage/v1/object/product-photos/$objectPath",
            "POST",
            bytes,
            contentType,
            mapOf("x-upsert" to "true")
        )
        objectPath
    }

    suspend fun butcherySales(shopId: String): JSONArray = query(
        "butchery_sales?select=*&shop_id=eq.$shopId&order=created_at.desc,id.desc&limit=1000"
    )

    suspend fun upsertButcheryConfig(
        shopId: String,
        enabled: Boolean,
        butcheryName: String,
        beefOnlyMode: Boolean,
        defaultBeefPricePerKgKsh: Int,
        paymentMethods: JSONArray,
        enabledCategories: JSONArray
    ): JSONObject = rpcObject(
        "upsert_butchery_config",
        JSONObject()
            .put("_shop", shopId)
            .put("_enabled", enabled)
            .put("_butchery_name", butcheryName)
            .put("_beef_only_mode", beefOnlyMode)
            .put("_default_beef_price_per_kg_ksh", defaultBeefPricePerKgKsh)
            .put("_payment_methods", paymentMethods)
            .put("_enabled_categories", enabledCategories)
    )

    suspend fun upsertButcheryCut(cut: JSONObject): JSONObject {
        val params = JSONObject()
            .put("_shop", cut.optString("shop_id"))
            .put("_id", cut.optString("id"))
            .put("_name", cut.optString("name"))
            .put("_category", cut.optString("category", ""))
            .put("_price_per_kg_ksh", cut.optInt("price_per_kg_ksh"))
            .put("_buying_price_per_kg_ksh", cut.optInt("buying_price_per_kg_ksh", 0))
            .put("_stock_grams", cut.optInt("stock_grams"))
            .put("_icon_key", cut.optString("icon_key", "beef"))
            .put("_active", cut.optBoolean("active", true))
            .put("_sort_order", cut.optInt("sort_order"))
            .put("_clear_photo", cut.optBoolean("clear_photo", false))
        cut.optNullableString("photo_path")?.let { path ->
            params.put("_photo_path", path)
        } ?: params.put("_photo_path", JSONObject.NULL)
        return rpcObject("upsert_butchery_cut", params)
    }

    suspend fun updateButcheryMeatPrice(shopId: String, meatName: String, pricePerKgKsh: Int): Int =
        rpcInt("update_butchery_meat_price", JSONObject()
            .put("_shop", shopId).put("_meat_name", meatName).put("_price_per_kg_ksh", pricePerKgKsh))

    suspend fun recordButcherySale(
        shopId: String,
        cutId: String,
        weightGrams: Int,
        totalKsh: Int,
        paymentMethod: String,
        entryMode: String,
        operationId: String,
        attendantName: String?
    ): JSONObject = rpcObject(
        "record_butchery_sale",
        JSONObject()
            .put("_shop", shopId).put("_cut_id", cutId).put("_weight_grams", weightGrams)
            .put("_total_ksh", totalKsh).put("_payment_method", paymentMethod)
            .put("_entry_mode", entryMode).put("_operation_id", operationId)
            .putNullable("_attendant_name", attendantName)
    )

    suspend fun undoLatestButcherySale(shopId: String, saleId: Long? = null): JSONObject =
        rpcObject("undo_latest_butchery_sale", JSONObject().put("_shop", shopId)
            .put("_sale_id", saleId ?: JSONObject.NULL))

    suspend fun serviceCounters(shopId: String): List<ServiceCounter> = buildList {
        val rows = query("service_counters?select=id,name,active&shop_id=eq.$shopId&active=eq.true&order=name.asc")
        for (index in 0 until rows.length()) rows.optJSONObject(index)?.let { row ->
            add(ServiceCounter(row.optString("id"), row.optString("name"), row.optBoolean("active", true)))
        }
    }

    suspend fun counterStock(shopId: String, counterId: String): Map<String, Int> = buildMap {
        val rows = rpcArray("counter_stock_report", JSONObject().put("_shop", shopId).put("_counter", counterId))
        for (index in 0 until rows.length()) rows.optJSONObject(index)?.let { row ->
            put(row.optString("product_id"), row.optInt("quantity"))
        }
    }

    suspend fun createServiceCounter(shopId: String, name: String): ServiceCounter {
        val row = rpcObject("create_service_counter", JSONObject().put("_shop", shopId).put("_name", name.trim()))
        return ServiceCounter(row.optString("id"), row.optString("name", name.trim()), row.optBoolean("active", true))
    }

    suspend fun renameServiceCounter(shopId: String, counterId: String, name: String): ServiceCounter {
        val row = rpcObject("rename_service_counter", JSONObject().put("_shop", shopId).put("_counter", counterId).put("_name", name.trim()))
        return ServiceCounter(row.optString("id", counterId), row.optString("name", name.trim()), row.optBoolean("active", true))
    }

    suspend fun deleteServiceCounter(shopId: String, counterId: String): JSONObject {
        return try {
            rpcObjectOrEmpty(
                "delete_service_counter",
                JSONObject().put("_shop", shopId).put("_counter", counterId)
            )
        } catch (error: Exception) {
            if (error is SupabaseApiException && error.statusCode == 404) {
                patch(
                    "service_counters?id=eq.$counterId&shop_id=eq.$shopId",
                    JSONObject().put("active", false)
                )
            } else {
                throw error
            }
        }
    }

    suspend fun counterSalesReport(shopId: String, fromIso: String, toIso: String): List<CounterReportRow> = buildList {
        val rows = rpcArray("counter_sales_report", JSONObject().put("_shop", shopId).put("_from", fromIso).put("_to", toIso))
        for (index in 0 until rows.length()) rows.optJSONObject(index)?.let { row ->
            add(CounterReportRow(
                counterId = row.optString("counter_id").takeIf(String::isNotBlank),
                counterName = row.optString("counter_name", "Unassigned"),
                saleCount = row.optLong("sale_count"),
                units = row.optLong("units"),
                revenueKsh = row.optLong("revenue")
            ))
        }
    }

    suspend fun diningTables(shopId: String): JSONArray =
        query("dining_tables?select=*&shop_id=eq.$shopId&archived=eq.false&order=created_at.asc,name.asc")

    suspend fun tableOrders(shopId: String): JSONArray = query(
        "table_orders?select=*&shop_id=eq.$shopId&order=served_at.asc"
    )

    suspend fun createDiningTable(shopId: String, name: String): JSONObject =
        rpcObject("create_dining_table", JSONObject().put("_shop", shopId).put("_name", name.trim()))

    suspend fun deleteDiningTable(shopId: String, tableId: String): JSONObject =
        rpcVoid("delete_dining_table", JSONObject().put("_shop", shopId).put("_table", tableId))

    suspend fun recordTableSale(
        shopId: String,
        tableId: String,
        productId: String,
        quantity: Int,
        unitName: String,
        unitPrice: Int
    ): JSONObject = rpcObject(
        "record_table_sale",
        JSONObject()
            .put("_shop", shopId)
            .put("_table", tableId)
            .put("_product", productId)
            .put("_qty", quantity)
            .put("_unit_name", unitName)
            .put("_unit_price", unitPrice)
    )

    suspend fun recordTableSaleFromCounter(
        shopId: String, tableId: String, productId: String, counterId: String,
        quantity: Int, unitName: String, unitPrice: Int, paymentMethod: String = "cash"
    ): JSONObject = rpcObject(
        "record_table_sale_from_counter",
        JSONObject().put("_shop", shopId).put("_table", tableId).put("_product", productId)
            .put("_counter", counterId).put("_qty", quantity).put("_unit_name", unitName).put("_unit_price", unitPrice).put("_payment_method", paymentMethod)
    )

    suspend fun settleTableBill(shopId: String, tableId: String, operationId: String, paymentMethod: String): JSONObject =
        rpcObject(
            "settle_table_bill",
            JSONObject()
                .put("_shop", shopId)
                .put("_table", tableId)
                .put("_operation_id", operationId)
                .put("_payment_method", paymentMethod)
        )

    suspend fun recordDispensationFromCounter(
        shopId: String,
        productId: String,
        counterId: String,
        quantity: Int,
        unitName: String,
        note: String?
    ): JSONObject = rpcObject(
        "record_dispensation_from_counter",
        JSONObject()
            .put("_shop", shopId)
            .put("_product", productId)
            .put("_counter", counterId)
            .put("_qty", quantity)
            .put("_unit_name", unitName)
            .putNullable("_note", note)
    )

    suspend fun recordSaleUnit(productId: String, quantity: Int, unitName: String, unitPrice: Int): JSONObject =
        rpcObject(
            "record_sale_unit",
            JSONObject()
                .put("_product", productId)
                .put("_qty", quantity)
                .put("_unit_name", unitName)
                .put("_unit_price", unitPrice)
        )

    suspend fun recordSaleUnitFromCounter(productId: String, counterId: String, quantity: Int, unitName: String, unitPrice: Int, paymentMethod: String = "cash"): JSONObject =
        rpcObject(
            "record_sale_unit_from_counter",
            JSONObject().put("_product", productId).put("_counter", counterId).put("_qty", quantity)
                .put("_unit_name", unitName).put("_unit_price", unitPrice)
                .put("_payment_method", paymentMethod)
        )

    suspend fun undoSale(shopId: String): JSONObject =
        rpcObject("undo_sale", JSONObject().put("_shop", shopId))

    suspend fun receiveStock(
        productId: String,
        quantity: Int,
        unitCost: Int,
        supplier: String? = null,
        reference: String? = null,
        notes: String? = null
    ): JSONObject = rpcObject(
        "receive_stock_with_cost",
        JSONObject()
            .put("_product", productId)
            .put("_qty", quantity)
            .put("_unit_cost", unitCost)
            .putNullable("_supplier", supplier)
            .putNullable("_reference", reference)
            .putNullable("_notes", notes)
    )

    suspend fun addFromCatalog(
        shopId: String,
        catalogId: String,
        quantity: Int,
        sellingPrice: Int,
        unitCost: Int
    ): JSONObject = rpcObject(
        "add_from_catalog_with_cost",
        JSONObject()
            .put("_shop", shopId)
            .put("_catalog", catalogId)
            .put("_qty", quantity)
            .put("_price", sellingPrice)
            .put("_unit_cost", unitCost)
    )

    suspend fun registerProduct(
        shopId: String,
        code: String,
        name: String,
        category: String,
        price: Int,
        quantity: Int,
        unitCost: Int,
        brand: String,
        size: String,
        saleUnits: JSONArray = JSONArray()
    ): JSONObject = rpcObject(
        "register_product_with_units",
        JSONObject()
            .put("_shop", shopId)
            .put("_code", code)
            .put("_name", name)
            .put("_price", price)
            .put("_qty", quantity.coerceAtLeast(0))
            .put("_photo_path", JSONObject.NULL)
            .put("_unit_cost", unitCost)
            .putNullable("_size", size.ifBlank { null })
            .put("_type", "beer")
            .putNullable("_brand", brand.ifBlank { null })
            .putNullable("_category", category.ifBlank { null })
            .put("_sale_units", saleUnits)
    )

    suspend fun adjustStock(productId: String, newStock: Int, reason: String?): JSONObject =
        rpcObject(
            "adjust_stock",
            JSONObject()
                .put("_product", productId)
                .put("_new_stock", newStock)
                .putNullable("_reason", reason)
        )

    suspend fun receiveStockAtCounter(counterId: String, productId: String, quantity: Int, unitCost: Int): JSONObject =
        rpcObject("receive_stock_at_counter", JSONObject().put("_counter", counterId).put("_product", productId).put("_qty", quantity).put("_unit_cost", unitCost))

    suspend fun addFromCatalogAtCounter(shopId: String, catalogId: String, counterId: String, quantity: Int, price: Int, unitCost: Int): JSONObject =
        rpcObject("add_from_catalog_at_counter", JSONObject().put("_shop", shopId).put("_catalog", catalogId).put("_counter", counterId).put("_qty", quantity).put("_price", price).put("_unit_cost", unitCost))

    suspend fun registerProductAtCounter(
        shopId: String,
        code: String,
        name: String,
        category: String,
        price: Int,
        quantity: Int,
        unitCost: Int,
        brand: String,
        size: String,
        counterId: String,
        saleUnits: JSONArray = JSONArray()
    ): JSONObject = rpcObject(
        "register_product_at_counter_with_units",
        JSONObject().put("_shop", shopId).put("_code", code).put("_name", name).put("_price", price)
            .put("_qty", quantity.coerceAtLeast(0)).put("_counter", counterId).put("_photo_path", JSONObject.NULL)
            .put("_unit_cost", unitCost).putNullable("_size", size.ifBlank { null }).put("_type", "beer")
            .putNullable("_brand", brand.ifBlank { null }).putNullable("_category", category.ifBlank { null })
            .put("_sale_units", saleUnits)
    )

    suspend fun adjustCounterStock(counterId: String, productId: String, newStock: Int, reason: String?): JSONObject =
        rpcObject("adjust_counter_stock", JSONObject().put("_counter", counterId).put("_product", productId).put("_new_stock", newStock).putNullable("_reason", reason))

    suspend fun transferCounterStock(shopId: String, productId: String, fromCounter: String, toCounter: String, quantity: Int, reason: String?) {
        rpcVoid("transfer_counter_stock", JSONObject().put("_shop", shopId).put("_product", productId).put("_from_counter", fromCounter).put("_to_counter", toCounter).put("_qty", quantity).putNullable("_reason", reason))
    }

    suspend fun undoSaleFromCounter(shopId: String): JSONObject =
        rpcObject("undo_sale_from_counter", JSONObject().put("_shop", shopId))

    suspend fun applyPosOperation(shopId: String, operationId: String, kind: String, payload: JSONObject): JSONObject {
        return try {
            rpcObjectOrEmpty(
                "apply_pos_operation",
                JSONObject()
                    .put("_shop", shopId)
                    .put("_operation_id", operationId)
                    .put("_kind", kind)
                    .put("_payload", payload)
            )
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (shouldFallbackFromApplyPosOperation(error)) {
                dispatchPosOperation(shopId, kind, payload)
            } else {
                throw error
            }
        }
    }

    suspend fun dispatchPosOperation(shopId: String, kind: String, payload: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val counterId = payload.optString("counter_id").takeIf(String::isNotBlank)
        when (kind) {
            "add_catalog_product" -> {
                val catalogId = payload.optString("catalog_id").takeIf(String::isNotBlank)
                var code = payload.optString("product_code", payload.optString("code"))
                var name = payload.optString("name")
                var brand = payload.optString("brand")
                var size = payload.optString("size")
                var category = payload.optString("category", "Beverage")
                val qty = payload.optInt("qty", payload.optInt("quantity", 1))
                val price = payload.optInt("price")
                val unitCost = payload.optInt("unit_cost")

                if (name.isBlank() && catalogId != null) {
                    val catRow = runCatching {
                        query("catalog_items?id=eq.$catalogId&select=code,name,brand,size,category").optJSONObject(0)
                    }.getOrNull()
                    if (catRow != null) {
                        name = catRow.optString("name", "")
                        if (code.isBlank()) code = catRow.optString("code", "")
                        if (brand.isBlank()) brand = catRow.optString("brand", "")
                        if (size.isBlank()) size = catRow.optString("size", "")
                        if (category.isBlank() || category == "Beverage") {
                            category = catRow.optString("category", "Beverage")
                        }
                    }
                }
                val resolvedCode = code.ifBlank { catalogId ?: ("ITEM_" + java.util.UUID.randomUUID().toString().take(8)) }
                val finalName = name.ifBlank { "Beverage" }

                // Step 1: Check if product already exists in this shop's stock
                if (resolvedCode.isNotBlank()) {
                    val existingRows = runCatching {
                        query("products?shop_id=eq.$shopId&code=eq.$resolvedCode&select=id")
                    }.getOrNull()
                    val existing = existingRows?.optJSONObject(0)
                    if (existing != null) {
                        val existingId = existing.getString("id")
                        try {
                            if (counterId != null) {
                                receiveStockAtCounter(counterId, existingId, qty, unitCost)
                            } else {
                                receiveStock(existingId, qty, unitCost)
                            }
                            return@withContext JSONObject().put("product_id", existingId).put("id", existingId)
                        } catch (recvErr: Exception) {
                            // If receive_stock_with_cost fails (e.g. HTTP 300 or missing overload), try receive_stock without cost
                            try {
                                if (counterId != null) {
                                    rpcObject("receive_stock_at_counter", JSONObject().put("_counter", counterId).put("_product", existingId).put("_qty", qty))
                                } else {
                                    rpcObject("receive_stock", JSONObject().put("_product", existingId).put("_qty", qty))
                                }
                                return@withContext JSONObject().put("product_id", existingId).put("id", existingId)
                            } catch (_: Exception) {
                                // Fall back to direct patch on products table stock
                                val currentStock = runCatching {
                                    query("products?id=eq.$existingId&select=stock").optJSONObject(0)?.optInt("stock", 0) ?: 0
                                }.getOrDefault(0)
                                patch("products?id=eq.$existingId", JSONObject().put("stock", currentStock + qty))
                                return@withContext JSONObject().put("product_id", existingId).put("id", existingId)
                            }
                        }
                    }
                }

                // Step 2: Try catalog RPCs across known variants
                var lastErr: Exception? = null
                if (catalogId != null) {
                    if (counterId != null) {
                        try {
                            return@withContext addFromCatalogAtCounter(shopId, catalogId, counterId, qty, price, unitCost)
                        } catch (e: Exception) {
                            lastErr = e
                            try {
                                return@withContext rpcObject("add_from_catalog_at_counter", JSONObject().put("_shop", shopId).put("_catalog", catalogId).put("_counter", counterId).put("_qty", qty).put("_price", price))
                            } catch (e2: Exception) {
                                lastErr = e2
                            }
                        }
                    } else {
                        try {
                            return@withContext addFromCatalog(shopId, catalogId, qty, price, unitCost)
                        } catch (e: Exception) {
                            lastErr = e
                            try {
                                return@withContext rpcObject("add_from_catalog", JSONObject().put("_shop", shopId).put("_catalog", catalogId).put("_qty", qty).put("_price", price))
                            } catch (e2: Exception) {
                                lastErr = e2
                            }
                        }
                    }
                }

                // Step 3: Fall back to registering product directly into shop stock
                if (resolvedCode.isNotBlank() && finalName.isNotBlank()) {
                    if (counterId != null) {
                        try {
                            return@withContext registerProductAtCounter(
                                shopId, resolvedCode, finalName, category, price, qty, unitCost, brand, size,
                                counterId, payload.optJSONArray("sale_units") ?: JSONArray()
                            )
                        } catch (e: Exception) {
                            lastErr = e
                            if (qty > 0) {
                                try {
                                    return@withContext rpcObject("register_product_at_counter", JSONObject().put("_shop", shopId).put("_code", resolvedCode).put("_name", finalName).put("_price", price).put("_qty", qty).put("_counter", counterId))
                                } catch (e2: Exception) {
                                    lastErr = e2
                                }
                            }
                        }
                    } else {
                        try {
                            return@withContext registerProduct(
                                shopId, resolvedCode, finalName, category, price, qty, unitCost, brand, size,
                                payload.optJSONArray("sale_units") ?: JSONArray()
                            )
                        } catch (e: Exception) {
                            lastErr = e
                            if (qty > 0) {
                                try {
                                    return@withContext rpcObject("register_product", JSONObject().put("_shop", shopId).put("_code", resolvedCode).put("_name", finalName).put("_price", price).put("_qty", qty))
                                } catch (e2: Exception) {
                                    lastErr = e2
                                }
                            }
                        }
                    }

                    // Direct REST insertion into products table if all RPCs fail
                    try {
                        val newProduct = JSONObject()
                            .put("shop_id", shopId)
                            .put("code", resolvedCode)
                            .put("name", finalName)
                            .putNullable("brand", brand.ifBlank { null })
                            .putNullable("size", size.ifBlank { null })
                            .put("category", category)
                            .put("price", price)
                            .put("stock", qty)
                        return@withContext insert("products", newProduct)
                    } catch (_: Exception) {
                        // ignore and throw lastErr
                    }
                }

                throw lastErr ?: IOException("Could not add catalog product to stock.")
            }
            "register_product" -> {
                val code = payload.optString("code", payload.optString("product_code"))
                val name = payload.optString("name")
                val category = payload.optString("category", "Beverage")
                val price = payload.optInt("price")
                val qty = payload.optInt("qty", payload.optInt("quantity", 1))
                val unitCost = payload.optInt("unit_cost")
                val brand = payload.optString("brand")
                val size = payload.optString("size")
                val saleUnits = payload.optJSONArray("sale_units") ?: JSONArray()
                if (counterId != null) {
                    registerProductAtCounter(shopId, code, name, category, price, qty, unitCost, brand, size, counterId, saleUnits)
                } else {
                    registerProduct(shopId, code, name, category, price, qty, unitCost, brand, size, saleUnits)
                }
            }
            "receive_stock" -> {
                val productId = payload.optString("product_id")
                val qty = payload.optInt("qty", payload.optInt("quantity", 1))
                val unitCost = payload.optInt("unit_cost")
                if (counterId != null) {
                    receiveStockAtCounter(counterId, productId, qty, unitCost)
                } else {
                    receiveStock(productId, qty, unitCost)
                }
            }
            "adjust_stock" -> {
                val productId = payload.optString("product_id")
                val newStock = payload.optInt("new_stock")
                val reason = payload.optString("reason", "Adjust stock")
                if (counterId != null) {
                    adjustCounterStock(counterId, productId, newStock, reason)
                } else {
                    adjustStock(productId, newStock, reason)
                }
            }
            "sale" -> {
                val productId = payload.optString("product_id")
                val qty = payload.optInt("qty", payload.optInt("quantity", 1))
                val unitName = payload.optString("unit_name", "Bottle")
                val unitPrice = payload.optInt("unit_price")
                val paymentMethod = payload.optString("payment_method", "cash")
                if (counterId != null) {
                    recordSaleUnitFromCounter(productId, counterId, qty, unitName, unitPrice, paymentMethod)
                } else {
                    recordSaleUnit(productId, qty, unitName, unitPrice)
                }
            }
            "table_sale" -> {
                val tableId = payload.optString("table_id")
                val productId = payload.optString("product_id")
                val qty = payload.optInt("qty", payload.optInt("quantity", 1))
                val unitName = payload.optString("unit_name", "Bottle")
                val unitPrice = payload.optInt("unit_price")
                if (counterId != null) {
                    recordTableSaleFromCounter(shopId, tableId, productId, counterId, qty, unitName, unitPrice, payload.optString("payment_method", "cash"))
                } else {
                    recordTableSale(shopId, tableId, productId, qty, unitName, unitPrice)
                }
            }
            "undo_sale" -> {
                if (counterId != null) {
                    undoSaleFromCounter(shopId)
                } else {
                    undoSale(shopId)
                }
            }
            "transfer_stock" -> {
                val productId = payload.optString("product_id")
                val fromCounter = payload.optString("from_counter_id")
                val toCounter = payload.optString("to_counter_id")
                val qty = payload.optInt("qty", 1)
                val reason = payload.optString("reason")
                transferCounterStock(shopId, productId, fromCounter, toCounter, qty, reason)
                JSONObject()
            }
            "update_product" -> {
                val productId = payload.optString("product_id")
                val patch = payload.optJSONObject("patch") ?: JSONObject()
                updateProduct(productId, patch)
            }
            else -> JSONObject()
        }
    }

    suspend fun updateProduct(productId: String, fields: JSONObject): JSONObject =
        patch("products?id=eq.$productId", fields)

    suspend fun adminBusinesses(): List<AdminBusiness> {
        val rows = rpcArray("admin_list_businesses", JSONObject())
        val parsed = buildList {
            for (index in 0 until rows.length()) {
                rows.optJSONObject(index)?.let { row ->
                    val rpcPhone = row.optNullableString("owner_phone")
                        ?: row.optNullableString("phone")
                        ?: row.optNullableString("ownerPhone")
                    add(
                        AdminBusiness(
                            shopId = row.optString("shop_id"),
                            shopName = row.optString("shop_name"),
                            status = row.optString("status"),
                            businessType = row.optString("business_type", "big_club"),
                            businessSize = row.optString("business_size", "medium"),
                            featureFlags = row.optJSONObject("feature_flags")?.keys()?.asSequence()?.filter { key -> row.optJSONObject("feature_flags")?.optBoolean(key, false) == true }?.toSet() ?: emptySet(),
                            ownerEmail = row.optString("owner_email"),
                            memberCount = row.optLong("member_count"),
                            productCount = row.optLong("product_count"),
                            stockUnits = row.optLong("stock_units"),
                            createdAt = row.optString("created_at"),
                            suspendedAt = row.optString("suspended_at").takeIf(String::isNotBlank),
                            closedAt = row.optString("closed_at").takeIf(String::isNotBlank),
                            lifecycleReason = row.optString("lifecycle_reason").takeIf(String::isNotBlank),
                            counterInventoryMode = row.optString("counter_inventory_mode", "shared"),
                            counterCount = row.optLong("counter_count", 1),
                            subscriptionStatus = row.optString("subscription_status", "unknown"),
                            trialEndsAt = row.optNullableString("trial_ends_at"),
                            subscriptionEndsAt = row.optNullableString("subscription_ends_at"),
                            subscriptionPriceKsh = row.optInt("subscription_price_ksh", 2500).let { if (it <= 0) 2500 else it },
                            subscriptionPlanDays = row.optInt("subscription_plan_days", 30).let { if (it <= 0) 30 else it },
                            lastPaymentAt = row.optNullableString("last_payment_at"),
                            lastPaymentReceipt = row.optNullableString("last_payment_receipt"),
                            lastPaymentPhone = row.optNullableString("last_payment_phone"),
                            customBillingNote = row.optNullableString("custom_billing_note"),
                            paymentLockActive = row.optBoolean("payment_lock_active", false),
                            paymentLockAmountKsh = row.optInt("payment_lock_amount_ksh", 0),
                            paymentLockReason = row.optNullableString("payment_lock_reason"),
                            paymentLockStartedAt = row.optNullableString("payment_lock_started_at"),
                            ownerPhone = rpcPhone
                        )
                    )
                }
            }
        }
        // Enrich owner_phone directly from public.shops if the RPC signature has not yet added owner_phone
        if (parsed.any { it.ownerPhone.isNullOrBlank() }) {
            val shopPhones = runCatching {
                val shopRows = query("shops?select=id,owner_phone")
                buildMap {
                    for (index in 0 until shopRows.length()) {
                        shopRows.optJSONObject(index)?.let { shop ->
                            val id = shop.optNullableString("id")
                            val phone = shop.optNullableString("owner_phone")
                            if (id != null && phone != null) put(id, phone)
                        }
                    }
                }
            }.getOrNull().orEmpty()
            if (shopPhones.isNotEmpty()) {
                return parsed.map { business ->
                    if (business.ownerPhone.isNullOrBlank()) {
                        business.copy(ownerPhone = shopPhones[business.shopId] ?: business.lastPaymentPhone)
                    } else {
                        business
                    }
                }
            }
        }
        return parsed
    }

    suspend fun adminDeleteBusiness(shopId: String): JSONObject {
        return try {
            rpcObjectOrEmpty(
                "admin_delete_business",
                JSONObject().put("p_shop_id", shopId)
            )
        } catch (error: Exception) {
            if (error is SupabaseApiException && error.statusCode == 404) {
                throw IOException(
                    "Delete business is not enabled on the Supabase backend yet. Apply the latest SQL migration (admin_delete_business) and try again.",
                    error
                )
            }
            throw error
        }
    }

    suspend fun adminPlatformBillingSettings(): PlatformBillingSettings =
        parsePlatformBillingSettings(rpcObject("admin_get_platform_billing_settings", JSONObject()))

    suspend fun adminUpdatePlatformBillingSettings(
        trialDurationDays: Int,
        subscriptionPriceKsh: Int
    ): PlatformBillingSettings = parsePlatformBillingSettings(
        rpcObject(
            "admin_update_platform_billing_settings",
            JSONObject()
                .put("p_trial_duration_days", trialDurationDays)
                .put("p_subscription_price_ksh", subscriptionPriceKsh)
        )
    )

    private fun parsePlatformBillingSettings(json: JSONObject) = PlatformBillingSettings(
        trialDurationDays = json.optInt("trial_duration_days", 14),
        subscriptionPriceKsh = json.optInt("subscription_price_ksh", 2500),
        updatedAt = json.optString("updated_at").takeIf(String::isNotBlank)
    )

    suspend fun adminSetBusinessStatus(shopId: String, status: String, reason: String?): AdminBusiness? {
        rpcObject(
            "admin_set_business_status",
            JSONObject()
                .put("_shop", shopId)
                .put("_status", status)
                .putNullable("_reason", reason)
        )
        return adminBusinesses().firstOrNull { it.shopId == shopId }
    }

    suspend fun adminSetBusinessType(
        shopId: String,
        businessType: String,
        counterInventoryMode: String? = null
    ): JSONObject {
        val payload = JSONObject()
            .put("p_shop_id", shopId)
            .put("p_business_type", businessType)
        if (!counterInventoryMode.isNullOrBlank()) {
            payload.put("p_counter_inventory_mode", counterInventoryMode)
        }
        return try {
            rpcObjectOrEmpty("admin_set_business_type", payload)
        } catch (error: Exception) {
            if (error is SupabaseApiException && error.statusCode == 404) {
                throw IOException(
                    "Club elevation is not enabled on the Supabase backend yet. Apply the latest SQL migration (admin_set_business_type) and try again.",
                    error
                )
            }
            throw error
        }
    }

    suspend fun adminCreateBusiness(
        name: String,
        ownerEmail: String?,
        businessType: String,
        businessSize: String,
        inventoryMode: String,
        counterCount: Int
    ): JSONObject =
        rpcObject(
            "admin_create_business_profile",
            JSONObject().put("_name", name.trim())
                .putNullable("_owner_email", ownerEmail?.trim()?.takeIf(String::isNotBlank))
                .put("_business_type", businessType)
                .put("_business_size", businessSize)
                .put("_counter_inventory_mode", inventoryMode)
                .put("_counter_count", counterCount)
        )

    suspend fun addMemberByEmail(shopId: String, email: String, role: String): JSONObject =
        rpcObject(
            "add_member_by_email",
            JSONObject()
                .put("_shop", shopId)
                .put("_email", email.trim())
                .put("_role", role)
        )

    suspend fun auditEvents(shopId: String = ""): List<AdminAuditEvent> {
        val path = if (shopId.isBlank()) {
            "audit_events?select=action,entity_type,actor_user_id,metadata,created_at&order=created_at.desc&limit=50"
        } else {
            "audit_events?shop_id=eq.$shopId&select=action,entity_type,actor_user_id,metadata,created_at&order=created_at.desc&limit=30"
        }
        val rows = query(path)
        return buildList {
            for (index in 0 until rows.length()) rows.optJSONObject(index)?.let { row ->
                add(AdminAuditEvent(row.optString("action"), row.optString("entity_type"), row.optString("actor_user_id").takeIf(String::isNotBlank), row.optJSONObject("metadata")?.toString() ?: "{}", row.optString("created_at")))
            }
        }
    }

    suspend fun initiateDarajaStkPush(
        shopId: String,
        phoneNumber: String
    ): DarajaStkResponse = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("shop_id", shopId)
            .put("phone_number", phoneNumber)

        try {
            val response = request("/functions/v1/daraja-stk-push", "POST", payload.toString(), true)
            val json = parseObject(response)
            val checkoutRequestId = json.optNullableString("checkout_request_id")
            val accepted = json.optBoolean("success", false) && checkoutRequestId != null
            DarajaStkResponse(
                success = accepted,
                checkoutRequestId = checkoutRequestId,
                merchantRequestId = json.optNullableString("merchant_request_id"),
                customerMessage = json.optNullableString("customer_message"),
                error = json.optNullableString("error")
                    ?: if (accepted) null else "The payment service did not return a valid M-Pesa checkout reference."
            )
        } catch (error: Exception) {
            DarajaStkResponse(
                success = false,
                checkoutRequestId = null,
                merchantRequestId = null,
                customerMessage = null,
                error = error.message ?: "Could not start the M-Pesa payment. Check payment status before retrying."
            )
        }
    }

    suspend fun checkDarajaStkStatus(shopId: String): SubscriptionStatusResult = withContext(Dispatchers.IO) {
        val json = rpcObject(
            "get_shop_subscription_status",
            JSONObject().put("p_shop_id", shopId)
        )
        SubscriptionStatusResult(
            shopId = json.optString("shop_id", shopId),
            shopName = json.optString("shop_name"),
            status = json.optString("status", "expired"),
            isEntitled = json.optBoolean("is_entitled", false),
            daysLeft = json.optInt("days_left", 0),
            trialEndsAt = json.optNullableString("trial_ends_at"),
            subscriptionEndsAt = json.optNullableString("subscription_ends_at"),
            subscriptionPriceKsh = json.optInt("subscription_price_ksh", 2500).let { if (it <= 0) 2500 else it },
            subscriptionPlanDays = json.optInt("subscription_plan_days", 30).let { if (it <= 0) 30 else it },
            lastPaymentAt = json.optNullableString("last_payment_at"),
            lastPaymentReceipt = json.optNullableString("last_payment_receipt"),
            latestCheckoutRequestId = json.optNullableString("latest_checkout_request_id"),
            latestPaymentStatus = json.optNullableString("latest_payment_status"),
            paymentLockActive = json.optBoolean("payment_lock_active", false),
            paymentLockAmountKsh = json.optInt("payment_lock_amount_ksh", 0),
            paymentLockReason = json.optNullableString("payment_lock_reason")
        )
    }

    suspend fun verifyDarajaPaymentStatus(
        shopId: String,
        checkoutRequestId: String? = null
    ): DarajaPaymentStatusResponse = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("shop_id", shopId)
        checkoutRequestId?.takeIf(String::isNotBlank)?.let {
            payload.put("checkout_request_id", it)
        }
        val json = parseObject(
            request("/functions/v1/daraja-stk-status", "POST", payload.toString(), true)
        )
        DarajaPaymentStatusResponse(
            success = json.optBoolean("success", false),
            paymentStatus = json.optNullableString("payment_status") ?: "unknown",
            checkoutRequestId = json.optNullableString("checkout_request_id"),
            resultCode = if (json.has("result_code") && !json.isNull("result_code")) json.optInt("result_code") else null,
            message = json.optNullableString("message"),
            error = json.optNullableString("error")
        )
    }

    suspend fun adminUpdateShopSubscription(
        shopId: String,
        priceKsh: Int? = null,
        endsAtIso: String? = null,
        status: String? = null,
        planDays: Int? = null,
        trialEndsAtIso: String? = null,
        note: String? = null
    ): JSONObject {
        // PostgREST resolves overloaded RPCs from the named keys supplied in
        // the JSON body. Send every declared parameter, including explicit
        // nulls, so the seven-parameter backend signature is unambiguous.
        val payload = JSONObject()
            .put("p_shop_id", shopId)
            .put("p_price_ksh", priceKsh ?: JSONObject.NULL)
            .putNullable("p_ends_at", endsAtIso)
            .putNullable("p_status", status)
            .put("p_plan_days", planDays ?: JSONObject.NULL)
            .putNullable("p_trial_ends_at", trialEndsAtIso)
            .putNullable("p_note", note)
        return rpcObject("admin_update_shop_subscription", payload)
    }

    suspend fun adminSetShopPaymentLock(
        shopId: String,
        locked: Boolean,
        amountKsh: Int? = null,
        reason: String? = null
    ): JSONObject {
        val payload = JSONObject()
            .put("p_shop_id", shopId)
            .put("p_locked", locked)
        if (amountKsh != null) payload.put("p_amount_ksh", amountKsh)
        if (reason != null) payload.put("p_reason", reason)
        return try {
            rpcObject("admin_set_shop_payment_lock", payload)
        } catch (error: Exception) {
            val messages = generateSequence<Throwable>(error) { it.cause }
                .mapNotNull { it.message }
                .toList()
            val missingRpc = (error is SupabaseApiException && error.statusCode == 404) ||
                messages.any { message ->
                    message.contains("PGRST202", ignoreCase = true) ||
                        (message.contains("admin_set_shop_payment_lock", ignoreCase = true) &&
                            (message.contains("not found", ignoreCase = true) || message.contains("schema cache", ignoreCase = true)))
                }
            if (missingRpc) {
                throw IOException(
                    "Instant payment-lock control is not enabled in this Supabase project. Verify the production migration history, apply 202611240002_superadmin_action_repairs.sql if it is missing, then refresh the PostgREST schema cache.",
                    error
                )
            }
            throw error
        }
    }

    private suspend fun authenticate(grantType: String, email: String, password: String): AuthSession =
        withContext(Dispatchers.IO) {
            val response = requestRaw(
                path = "/auth/v1/token?grant_type=$grantType",
                method = "POST",
                body = JSONObject().put("email", email.trim()).put("password", password).toString(),
                authenticated = false
            )
            val json = parseObject(response.body)
            val user = json.optJSONObject("user")
                ?: throw IOException(json.optString("msg", "Authentication failed"))
            val created = AuthSession(
                accessToken = json.optString("access_token"),
                refreshToken = json.optString("refresh_token"),
                userId = user.optString("id"),
                email = user.optString("email").takeIf(String::isNotBlank)
            )
            if (created.accessToken.isBlank() || created.refreshToken.isBlank()) {
                throw IOException("Authentication response did not include a session")
            }
            saveSession(created)
            created
        }

    /** Accept both deployed QR response formats: direct Supabase tokens and
     * the legacy temporary email/password credentials. */
    suspend fun authenticateApprovedAccess(payload: JSONObject): AuthSession {
        val accessToken = payload.optString("access_token").takeIf(String::isNotBlank)
        val refreshToken = payload.optString("refresh_token").takeIf(String::isNotBlank)
        if (accessToken != null && refreshToken != null) {
            val user = payload.optJSONObject("user")
            val created = AuthSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = payload.optString("user_id").ifBlank { user?.optString("id").orEmpty() },
                email = payload.optString("email").takeIf(String::isNotBlank)
                    ?: user?.optString("email")?.takeIf(String::isNotBlank)
            )
            saveSession(created)
            return created
        }
        val email = payload.optString("email").trim()
        val password = payload.optString("password")
        require(email.isNotBlank() && password.isNotBlank()) {
            "QR approval did not return a usable enrollment session. Deploy the current QR enrollment functions and try again."
        }
        return authenticate("password", email, password)
    }

    private suspend fun query(path: String): JSONArray =
        parseArray(request("/rest/v1/$path", "GET", null, true))

    private suspend fun patch(path: String, body: JSONObject): JSONObject {
        val response = request("/rest/v1/$path", "PATCH", body.toString(), true)
        val rows = parseArray(response)
        return rows.optJSONObject(0) ?: body
    }

    suspend fun insert(path: String, body: JSONObject): JSONObject {
        val response = request("/rest/v1/$path", "POST", body.toString(), true)
        val trimmed = response.trim()
        return when {
            trimmed.startsWith("[") -> parseArray(trimmed).optJSONObject(0) ?: body
            trimmed.startsWith("{") -> parseObject(trimmed)
            else -> body
        }
    }

    private suspend fun rpcObject(name: String, args: JSONObject): JSONObject {
        val body = request("/rest/v1/rpc/$name", "POST", args.toString(), true)
        val trimmed = body.trim()
        return when {
            trimmed.startsWith("[") -> parseArray(trimmed).optJSONObject(0)
                ?: throw IOException("RPC $name returned no row")
            trimmed.startsWith("{") -> parseObject(trimmed)
            else -> {
                val clean = trimmed.removeSurrounding("\"").trim()
                JSONObject().put("shop_id", clean).put("id", clean)
            }
        }
    }

    private suspend fun rpcObjectOrEmpty(name: String, args: JSONObject): JSONObject {
        val body = request("/rest/v1/rpc/$name", "POST", args.toString(), true).trim()
        return when {
            body.isBlank() || body == "null" -> JSONObject()
            body.startsWith("[") -> parseArray(body).optJSONObject(0) ?: JSONObject()
            else -> parseObject(body)
        }
    }

    private suspend fun rpcVoid(name: String, args: JSONObject): JSONObject {
        request("/rest/v1/rpc/$name", "POST", args.toString(), true)
        return JSONObject()
    }

    private suspend fun rpcBoolean(name: String, args: JSONObject): Boolean =
        request("/rest/v1/rpc/$name", "POST", args.toString(), true).trim().equals("true", ignoreCase = true)

    private suspend fun rpcInt(name: String, args: JSONObject): Int =
        request("/rest/v1/rpc/$name", "POST", args.toString(), true).trim().toIntOrNull() ?: 0

    private suspend fun rpcArray(name: String, args: JSONObject): JSONArray {
        val body = request("/rest/v1/rpc/$name", "POST", args.toString(), true)
        return parseArray(body)
    }

    private suspend fun request(path: String, method: String, body: String?, authenticated: Boolean): String {
        val response = requestRaw(path, method, body, authenticated)
        return response.body
    }

    private suspend fun <T> withNetworkRetry(block: suspend () -> T): T {
        var lastError: IOException? = null
        repeat(3) { attempt ->
            try {
                return block()
            } catch (error: IOException) {
                if (error !is UnknownHostException && error !is ConnectException && error !is SocketTimeoutException) throw error
                lastError = error
                if (attempt < 2) delay((attempt + 1) * 1_000L)
            }
        }
        throw IOException("Unable to reach the sign-in service. Check the phone's internet or DNS connection, then try again.", lastError)
    }

    private suspend fun requestBinary(
        path: String,
        method: String,
        body: ByteArray,
        contentType: String,
        extraHeaders: Map<String, String> = emptyMap(),
        retryOnUnauthorized: Boolean = true
    ): HttpResponse = withContext(Dispatchers.IO) {
        val requestSession = session ?: throw IOException("Not signed in")
        val mediaType = contentType.toMediaType()
        val requestBuilder = Request.Builder()
            .url(baseUrl + path)
            .method(method, body.toRequestBody(mediaType))
            .header("apikey", publishableKey)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer ${requestSession.accessToken}")
        extraHeaders.forEach { (key, value) -> requestBuilder.header(key, value) }

        val (status, text) = httpClient.newCall(requestBuilder.build()).execute().use { response ->
            response.code to (response.body?.string().orEmpty())
        }
        if (status == HttpURLConnection.HTTP_UNAUTHORIZED && retryOnUnauthorized) {
            when (refreshSession(requestSession.accessToken, requestSession.userId)) {
                RefreshOutcome.REFRESHED -> return@withContext requestBinary(path, method, body, contentType, extraHeaders, false)
                RefreshOutcome.INVALID_REFRESH_TOKEN -> throw SupabaseUnauthorizedException("Session expired. Please sign in again.")
                RefreshOutcome.RETRYABLE_FAILURE -> throw IOException("Session refresh is temporarily unavailable. Check the connection and try again.")
            }
        }
        if (status !in 200..299) throw SupabaseApiException(status, extractError(text, status))
        HttpResponse(status, text)
    }

    private suspend fun requestRaw(
        path: String,
        method: String,
        body: String?,
        authenticated: Boolean,
        retryOnUnauthorized: Boolean = true
    ): HttpResponse = withContext(Dispatchers.IO) {
        val requestSession = if (authenticated) session ?: throw IOException("Not signed in") else null
        val requestBody = when {
            body != null -> body.toRequestBody(jsonMediaType)
            method.equals("POST", ignoreCase = true) ||
                method.equals("PUT", ignoreCase = true) ||
                method.equals("PATCH", ignoreCase = true) -> ByteArray(0).toRequestBody(jsonMediaType)
            else -> null
        }
        val requestBuilder = Request.Builder()
            .url(baseUrl + path)
            .method(method.uppercase(), requestBody)
            .header("apikey", publishableKey)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
        if (path.startsWith("/rest/v1/") && !path.startsWith("/rest/v1/rpc/") && (method == "POST" || method == "PATCH")) {
            requestBuilder.header("Prefer", "return=representation")
        }
        if (authenticated) {
            requestBuilder.header("Authorization", "Bearer ${requestSession!!.accessToken}")
        }
        val client = if (path.startsWith("/functions/v1/daraja-stk-")) darajaHttpClient else httpClient
        val (status, text) = client.newCall(requestBuilder.build()).execute().use { response ->
            response.code to (response.body?.string().orEmpty())
        }
        if (status == HttpURLConnection.HTTP_UNAUTHORIZED && authenticated && retryOnUnauthorized) {
            when (refreshSession(requestSession!!.accessToken, requestSession.userId)) {
                RefreshOutcome.REFRESHED -> return@withContext requestRaw(path, method, body, authenticated, false)
                RefreshOutcome.INVALID_REFRESH_TOKEN -> throw SupabaseUnauthorizedException("Session expired. Please sign in again.")
                RefreshOutcome.RETRYABLE_FAILURE -> throw IOException("Session refresh is temporarily unavailable. Check the connection and try again.")
            }
        }
        if (status !in 200..299) throw SupabaseApiException(status, extractError(text, status))
        HttpResponse(status, text)
    }

    private suspend fun refreshSession(staleAccessToken: String, expectedUserId: String): RefreshOutcome =
        refreshMutex.withLock {
            val old = session ?: return@withLock RefreshOutcome.INVALID_REFRESH_TOKEN
            if (old.userId != expectedUserId) return@withLock RefreshOutcome.INVALID_REFRESH_TOKEN
            // Another request may already have rotated the refresh token while this
            // request was in flight; reuse that session rather than rotating twice.
            if (old.accessToken != staleAccessToken) return@withLock RefreshOutcome.REFRESHED
            try {
                val response = requestRaw(
                    "/auth/v1/token?grant_type=refresh_token",
                    "POST",
                    JSONObject().put("refresh_token", old.refreshToken).toString(),
                    authenticated = false,
                    retryOnUnauthorized = false
                )
                val json = parseObject(response.body)
                val user = json.optJSONObject("user")
                val renewed = AuthSession(
                    accessToken = json.optString("access_token"),
                    refreshToken = json.optString("refresh_token", old.refreshToken),
                    userId = user?.optString("id")?.takeIf(String::isNotBlank) ?: old.userId,
                    email = user?.optString("email")?.takeIf(String::isNotBlank) ?: old.email
                )
                if (renewed.accessToken.isBlank() || renewed.userId != expectedUserId) {
                    RefreshOutcome.RETRYABLE_FAILURE
                } else {
                    saveSession(renewed)
                    RefreshOutcome.REFRESHED
                }
            } catch (error: SupabaseApiException) {
                if (shouldClearSessionForRefreshFailure(error.statusCode, error.message.orEmpty())) {
                    val savedSuperadminToken = sessionStore.getSuperadminToken()
                    if (!savedSuperadminToken.isNullOrBlank()) {
                        try {
                            val cleanToken = savedSuperadminToken.trim()
                            val json = parseObject(requestRaw("/functions/v1/redeem-superadmin-token", "POST", JSONObject().put("token", cleanToken).toString(), false, false).body)
                            val accessTok = json.optString("access_token").takeIf(String::isNotBlank)
                            val refreshTok = json.optString("refresh_token").takeIf(String::isNotBlank)
                            val usr = json.optJSONObject("user")
                            if (accessTok != null && refreshTok != null) {
                                val renewedAdmin = AuthSession(accessTok, refreshTok, usr?.optString("id").orEmpty(), usr?.optString("email").takeIf { !it.isNullOrBlank() })
                                saveSession(renewedAdmin)
                                return@withLock RefreshOutcome.REFRESHED
                            }
                        } catch (_: Exception) {
                            // If auto-renewal with token fails, fall through to invalid token
                        }
                    }
                    RefreshOutcome.INVALID_REFRESH_TOKEN
                } else {
                    RefreshOutcome.RETRYABLE_FAILURE
                }
            } catch (_: Exception) {
                // Timeouts, connectivity errors, malformed/transient responses and
                // server failures must not destroy a still-recoverable refresh token.
                RefreshOutcome.RETRYABLE_FAILURE
            }
        }

    private fun saveSession(value: AuthSession) {
        session = value
        onAccessTokenUpdated?.invoke(value.accessToken)
        sessionStore.save(
            JSONObject()
                .put("access_token", value.accessToken)
                .put("refresh_token", value.refreshToken)
                .put("user_id", value.userId)
                .putNullable("email", value.email)
                .toString()
        )
    }

    private fun loadSession(): AuthSession? = runCatching {
        val json = sessionStore.read()?.let(::JSONObject) ?: return@runCatching null
        AuthSession(
            accessToken = json.getString("access_token"),
            refreshToken = json.getString("refresh_token"),
            userId = json.getString("user_id"),
            email = json.optString("email").takeIf(String::isNotBlank)
        )
    }.getOrNull()

    private fun parseObject(body: String): JSONObject =
        JSONObject(body.ifBlank { "{}" })

    private fun parseArray(body: String): JSONArray =
        JSONArray(body.ifBlank { "[]" })

    private fun extractError(body: String, status: Int): String = runCatching {
        val trimmed = body.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            if (arr.length() > 0) {
                val first = arr.optJSONObject(0)
                val msg = first?.optString("message")?.takeIf(String::isNotBlank)
                    ?: first?.optString("hint")?.takeIf(String::isNotBlank)
                    ?: first?.optString("details")?.takeIf(String::isNotBlank)
                if (msg != null) return@runCatching msg
            }
        }
        val json = JSONObject(trimmed)
        val raw = json.optString("message").ifBlank {
            json.optString("error_description").ifBlank {
                json.optString("msg").ifBlank {
                    json.optString("error").ifBlank {
                        json.optString("code").ifBlank {
                            json.optString("hint").ifBlank { "Request failed ($status)" }
                        }
                    }
                }
            }
        }
        val extraDetail = json.optString("details").takeIf(String::isNotBlank)
            ?: json.optString("hint").takeIf(String::isNotBlank)
        val mapped = when (raw) {
            "subscription_expired" -> "Subscription expired. Your saved POS changes remain on this phone and will sync after the business renews."
            "business_payment_locked" -> "This business is payment-locked by the platform administrator. Saved POS changes are retained until access is restored."
            "passkey_not_found", "invalid_passkey", "passkey_invalid" -> "Passkey not recognized or already redeemed. Ask the business owner for a new passkey."
            "passkey_expired", "passkey_expired_or_used", "invalid_or_expired_passkey" -> "This passkey has expired or was already used. Ask the business owner to generate a new passkey."
            "Email not confirmed", "email_not_confirmed" ->
                "Email not confirmed. Check your inbox (including spam) for the confirmation message before signing in."
            "Invalid login credentials" -> "Invalid email or password. Check both and try again."
            else -> raw
        }
        if (extraDetail != null && !mapped.contains(extraDetail, ignoreCase = true) && mapped == raw) {
            "$mapped: $extraDetail"
        } else {
            mapped
        }
    }.getOrDefault(body.ifBlank { "Request failed ($status)" })

    private fun JSONObject.putNullable(key: String, value: String?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    private data class HttpResponse(val status: Int, val body: String)
    private val baseUrl: String
        get() = BuildConfig.SUPABASE_URL.trimEnd('/')

    private val publishableKey: String
        get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY
}
