package com.example.billing

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.data.model.UserProfile
import java.text.DateFormat
import java.util.Date

sealed interface SubscriptionStatusUi {
    val tier: PlanTier
    val isActivePremium: Boolean

    data object Free : SubscriptionStatusUi {
        override val tier: PlanTier = PlanTier.FREE
        override val isActivePremium: Boolean = false
    }

    data class ActivePremium(
        val expiresAtMillis: Long?,
        val autoRenew: Boolean,
        val productId: String,
    ) : SubscriptionStatusUi {
        override val tier: PlanTier = PlanTier.PREMIUM
        override val isActivePremium: Boolean = true
    }

    data class CanceledGracePeriod(
        val expiresAtMillis: Long?,
        val productId: String,
    ) : SubscriptionStatusUi {
        override val tier: PlanTier = PlanTier.PREMIUM
        override val isActivePremium: Boolean = true
    }

    data class ExpiredOrPastDue(val status: String) : SubscriptionStatusUi {
        override val tier: PlanTier = PlanTier.FREE
        override val isActivePremium: Boolean = false
    }
}

/**
 * Zero-trust subscription resolver and Google Play management helper.
 *
 * IMPORTANT: Never unlocks Premium locally without server-verified fields in Firestore
 * (`/users/{uid}.subscriptionTier`, `subscriptionStatus`, `subscriptionExpiresAt`) written
 * exclusively by a trusted backend after verifying the Google Play Billing purchase token.
 */
object SubscriptionManager {
    const val PRODUCT_ID = PlanLimits.PREMIUM_PRODUCT_ID
    const val MONTHLY_PRICE_LABEL = "${PlanLimits.PREMIUM_MONTHLY_PRICE_USD} / month"

    fun resolveStatus(profile: UserProfile?): SubscriptionStatusUi {
        if (profile == null) return SubscriptionStatusUi.Free
        val nowSeconds = System.currentTimeMillis() / 1000L
        val status = profile.subscriptionStatus.lowercase()
        val tier = PlanTier.fromCode(profile.subscriptionTier)
        val expiresMillis = profile.subscriptionExpiresAt?.toDate()?.time
        val productId = profile.subscriptionProductId?.takeIf { it.isNotBlank() } ?: PRODUCT_ID

        if (tier == PlanTier.PREMIUM && profile.hasVerifiedActivePremium(nowSeconds)) {
            return if (status == "canceled" || !profile.subscriptionAutoRenew) {
                SubscriptionStatusUi.CanceledGracePeriod(
                    expiresAtMillis = expiresMillis,
                    productId = productId,
                )
            } else {
                SubscriptionStatusUi.ActivePremium(
                    expiresAtMillis = expiresMillis,
                    autoRenew = profile.subscriptionAutoRenew,
                    productId = productId,
                )
            }
        }

        return when (status) {
            "expired", "past_due" -> SubscriptionStatusUi.ExpiredOrPastDue(status)
            else -> SubscriptionStatusUi.Free
        }
    }

    fun formatExpiryDate(millis: Long?): String {
        if (millis == null || millis <= 0L) return ""
        return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
    }

    fun openGooglePlaySubscriptions(context: Context) {
        val packageName = context.packageName
        val uri = Uri.parse(
            "https://play.google.com/store/account/subscriptions?sku=$PRODUCT_ID&package=$packageName"
        )
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
