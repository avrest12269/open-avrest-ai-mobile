package com.example

import com.example.billing.SubscriptionManager
import com.example.billing.SubscriptionStatusUi
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.data.model.UserProfile
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class FreemiumPlanTest {

    @Test
    fun freePlanEnforcesFourDailyImagesAndLocksImageGen() {
        val free = PlanLimits.forTier(PlanTier.FREE)
        assertEquals(4, free.maxDailyImageUploads)
        assertEquals(30, free.maxDailyChats)
        assertEquals(2, free.maxDailyPdfAnalyses)
        assertEquals(0, free.maxDailyImageGenerations)
        assertEquals(5, free.maxMemories)
        assertTrue(free.adsEnabled)
        assertFalse(free.deepReasoningEnabled)
    }

    @Test
    fun premiumPlanUnlocksHigherLimitsAndDisablesAds() {
        val premium = PlanLimits.forTier(PlanTier.PREMIUM)
        assertEquals("$4.00", PlanLimits.PREMIUM_MONTHLY_PRICE_USD)
        assertEquals(40, premium.maxDailyImageUploads)
        assertEquals(300, premium.maxDailyChats)
        assertEquals(30, premium.maxDailyPdfAnalyses)
        assertEquals(20, premium.maxDailyImageGenerations)
        assertEquals(20, premium.maxMemories)
        assertFalse(premium.adsEnabled)
        assertTrue(premium.deepReasoningEnabled)
    }

    @Test
    fun subscriptionResolverNeverUnlocksWithoutFutureVerifiedExpiry() {
        val unverified = UserProfile(
            subscriptionTier = "premium",
            subscriptionStatus = "active",
            subscriptionExpiresAt = null,
        )
        assertFalse(unverified.hasVerifiedActivePremium())
        assertEquals(SubscriptionStatusUi.Free, SubscriptionManager.resolveStatus(unverified))

        val expired = UserProfile(
            subscriptionTier = "premium",
            subscriptionStatus = "active",
            subscriptionExpiresAt = Timestamp(Date(System.currentTimeMillis() - 60_000L)),
        )
        assertFalse(expired.hasVerifiedActivePremium())
        assertEquals(SubscriptionStatusUi.Free, SubscriptionManager.resolveStatus(expired))
    }

    @Test
    fun subscriptionResolverRecognizesActiveAndCanceledGracePeriod() {
        val future = Timestamp(Date(System.currentTimeMillis() + 86_400_000L))
        val active = UserProfile(
            subscriptionTier = "premium",
            subscriptionStatus = "active",
            subscriptionExpiresAt = future,
            subscriptionAutoRenew = true,
            subscriptionProductId = PlanLimits.PREMIUM_PRODUCT_ID,
        )
        val activeStatus = SubscriptionManager.resolveStatus(active)
        assertTrue(activeStatus is SubscriptionStatusUi.ActivePremium)
        assertTrue(activeStatus.isActivePremium)

        val canceledGrace = active.copy(
            subscriptionStatus = "canceled",
            subscriptionAutoRenew = false,
        )
        val graceStatus = SubscriptionManager.resolveStatus(canceledGrace)
        assertTrue(graceStatus is SubscriptionStatusUi.CanceledGracePeriod)
        assertTrue(graceStatus.isActivePremium)

        val pastDue = UserProfile(
            subscriptionTier = "free",
            subscriptionStatus = "past_due",
        )
        assertTrue(SubscriptionManager.resolveStatus(pastDue) is SubscriptionStatusUi.ExpiredOrPastDue)
    }
}
