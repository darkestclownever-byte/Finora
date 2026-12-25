package com.ultrahacker.finora.data

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val MONTHLY_NO_ADS_PRODUCT_ID = "finora_no_ads_monthly"
internal const val YEARLY_NO_ADS_PRODUCT_ID = "finora_no_ads_yearly"

internal data class SubscriptionPlan(
    val productId: String,
    val details: ProductDetails,
    val offerToken: String,
    val formattedPrice: String,
    val periodLabel: String
)

internal data class SubscriptionUiState(
    val billingReady: Boolean = false,
    val adsRemoved: Boolean = false,
    val manualAdFree: Boolean = false,
    val manualAdFreeExpiresAtMillis: Long? = null,
    val loading: Boolean = true,
    val plans: List<SubscriptionPlan> = emptyList(),
    val message: String = ""
)

/** Play Billing client for the two auto-renewing ad-free plans. */
internal class SubscriptionManager(context: Context) : PurchasesUpdatedListener {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("finora_billing", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(
        SubscriptionUiState(adsRemoved = preferences.getBoolean("ads_removed", false))
    )
    val state = mutableState.asStateFlow()

    private val firebaseAuth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var playPurchaseAdsRemoved = preferences.getBoolean("ads_removed", false)
    private var manualAdFree = false
    private var manualAdFreeExpiresAtMillis: Long? = null
    private var manualEntitlementListener: ListenerRegistration? = null
    private val manualGrantExpiry = Runnable {
        manualAdFree = false
        manualAdFreeExpiresAtMillis = null
        publishAdFreeState()
    }
    private val authStateListener = FirebaseAuth.AuthStateListener { auth ->
        manualEntitlementListener?.remove()
        manualEntitlementListener = null
        mainHandler.removeCallbacks(manualGrantExpiry)
        manualAdFree = false
        manualAdFreeExpiresAtMillis = null
        publishAdFreeState()

        val uid = auth.currentUser?.uid
        if (uid != null) {
            manualEntitlementListener = firestore.collection("users").document(uid)
                .collection("entitlements").document("adFree")
                .addSnapshotListener { snapshot, error ->
                    if (firebaseAuth.currentUser?.uid != uid) return@addSnapshotListener
                    if (error != null) {
                        mainHandler.removeCallbacks(manualGrantExpiry)
                        manualAdFree = false
                        manualAdFreeExpiresAtMillis = null
                        publishAdFreeState()
                        return@addSnapshotListener
                    }
                    val rawExpiry = snapshot?.get("expiresAt")
                    val expiryMillis = (rawExpiry as? Timestamp)?.toDate()?.time
                    val expiryIsValid = rawExpiry == null || expiryMillis != null
                    manualAdFreeExpiresAtMillis = expiryMillis
                    manualAdFree = snapshot?.getBoolean("enabled") == true && expiryIsValid &&
                        (expiryMillis == null || expiryMillis > System.currentTimeMillis())
                    scheduleManualGrantExpiry()
                    publishAdFreeState()
                }
        }
    }

    private val billingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build()
        )
        .enableAutoServiceReconnection()
        .build()

    init {
        firebaseAuth.addAuthStateListener(authStateListener)
        connect()
    }

    private fun connect() {
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                    mutableState.value = mutableState.value.copy(
                        loading = false,
                        message = result.debugMessage.ifBlank { "Google Play Billing is unavailable." }
                    )
                    return
                }
                mutableState.value = mutableState.value.copy(billingReady = true, message = "")
                queryPlans()
                refreshPurchases()
            }

            override fun onBillingServiceDisconnected() {
                mutableState.value = mutableState.value.copy(
                    billingReady = false,
                    message = "Google Play connection was interrupted. Try again shortly."
                )
            }
        })
    }

    private fun queryPlans() {
        val products = listOf(
            MONTHLY_NO_ADS_PRODUCT_ID,
            YEARLY_NO_ADS_PRODUCT_ID
        ).map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(products).build()
        billingClient.queryProductDetailsAsync(params) { result, detailsResult ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                mutableState.value = mutableState.value.copy(
                    loading = false,
                    message = result.debugMessage.ifBlank { "Could not load subscription plans." }
                )
                return@queryProductDetailsAsync
            }
            val plans = detailsResult.productDetailsList.mapNotNull { details ->
                val offer = details.subscriptionOfferDetails?.firstOrNull() ?: return@mapNotNull null
                val recurringPrice = offer.pricingPhases.pricingPhaseList.lastOrNull()?.formattedPrice
                    ?: return@mapNotNull null
                val label = when (details.productId) {
                    MONTHLY_NO_ADS_PRODUCT_ID -> "Monthly"
                    YEARLY_NO_ADS_PRODUCT_ID -> "Yearly"
                    else -> return@mapNotNull null
                }
                SubscriptionPlan(details.productId, details, offer.offerToken, recurringPrice, label)
            }
            mutableState.value = mutableState.value.copy(
                loading = false,
                plans = plans,
                message = if (plans.isEmpty()) "Plans are not available yet. Configure both subscriptions and their base plans in Google Play Console, then install from a Play test track." else ""
            )
        }
    }

    fun refreshPurchases() {
        if (!billingClient.isReady) {
            mutableState.value = mutableState.value.copy(message = "Connect to Google Play to restore purchases.")
            return
        }
        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
        ) { result, purchases ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                mutableState.value = mutableState.value.copy(
                    message = result.debugMessage.ifBlank { "Could not restore purchases." }
                )
                return@queryPurchasesAsync
            }
            val active = purchases.filter {
                it.purchaseState == Purchase.PurchaseState.PURCHASED &&
                    it.products.any { productId -> productId == MONTHLY_NO_ADS_PRODUCT_ID || productId == YEARLY_NO_ADS_PRODUCT_ID }
            }
            setPlayPurchaseAdsRemoved(active.isNotEmpty())
            active.forEach(::acknowledgeIfNeeded)
            mutableState.value = mutableState.value.copy(message = "")
        }
    }

    fun purchase(activity: Activity, productId: String) {
        val plan = mutableState.value.plans.firstOrNull { it.productId == productId }
        if (!billingClient.isReady || plan == null) {
            mutableState.value = mutableState.value.copy(message = "This plan is not available in Google Play yet.")
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(plan.details)
            .setOfferToken(plan.offerToken)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK &&
            result.responseCode != BillingClient.BillingResponseCode.USER_CANCELED
        ) {
            mutableState.value = mutableState.value.copy(
                message = result.debugMessage.ifBlank { "Google Play could not start the purchase." }
            )
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases.orEmpty().forEach(::processPurchase)
            BillingClient.BillingResponseCode.USER_CANCELED -> Unit
            else -> mutableState.value = mutableState.value.copy(
                message = result.debugMessage.ifBlank { "Purchase could not be completed." }
            )
        }
    }

    private fun processPurchase(purchase: Purchase) {
        val isOurPlan = purchase.products.any {
            it == MONTHLY_NO_ADS_PRODUCT_ID || it == YEARLY_NO_ADS_PRODUCT_ID
        }
        if (!isOurPlan) return
        when (purchase.purchaseState) {
            Purchase.PurchaseState.PURCHASED -> {
                setPlayPurchaseAdsRemoved(true)
                acknowledgeIfNeeded(purchase)
                mutableState.value = mutableState.value.copy(message = "Subscription active. Ads are removed.")
            }
            Purchase.PurchaseState.PENDING -> mutableState.value = mutableState.value.copy(
                message = "Purchase is pending. Ads will be removed after Google Play confirms payment."
            )
        }
    }

    private fun acknowledgeIfNeeded(purchase: Purchase) {
        if (purchase.isAcknowledged || !billingClient.isReady) return
        billingClient.acknowledgePurchase(
            AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
        ) { result ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                mutableState.value = mutableState.value.copy(
                    message = result.debugMessage.ifBlank { "Subscription purchased; Google Play acknowledgement is still pending." }
                )
            }
        }
    }

    private fun setPlayPurchaseAdsRemoved(removed: Boolean) {
        playPurchaseAdsRemoved = removed
        publishAdFreeState()
    }

    private fun publishAdFreeState() {
        preferences.edit().putBoolean("ads_removed", playPurchaseAdsRemoved).apply()
        mutableState.value = mutableState.value.copy(
            adsRemoved = playPurchaseAdsRemoved || manualAdFree,
            manualAdFree = manualAdFree,
            manualAdFreeExpiresAtMillis = manualAdFreeExpiresAtMillis
        )
    }

    private fun scheduleManualGrantExpiry() {
        mainHandler.removeCallbacks(manualGrantExpiry)
        val expiresAt = manualAdFreeExpiresAtMillis ?: return
        if (manualAdFree) {
            mainHandler.postDelayed(manualGrantExpiry, (expiresAt - System.currentTimeMillis()).coerceAtLeast(0L))
        }
    }

    fun close() {
        firebaseAuth.removeAuthStateListener(authStateListener)
        manualEntitlementListener?.remove()
        manualEntitlementListener = null
        mainHandler.removeCallbacks(manualGrantExpiry)
        if (billingClient.isReady) billingClient.endConnection()
    }
}
