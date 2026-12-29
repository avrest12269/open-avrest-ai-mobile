# Open Avrest AI — Server-Side Subscription Verification & Scaling Blueprint

The Android app uses **zero-trust subscription status enforcement**: clients can **never** activate Premium on their own in Firestore (`firestore.rules` blocks all client writes to `subscriptionTier`, `subscriptionStatus`, `subscriptionExpiresAt`, and `subscriptionAutoRenew`).

## 1. Google Play Billing Setup (`$4.00 / month`)
1. Open **Google Play Console** → your app (`com.aistudio.openavrestai.qvxkmp`) → **Monetize → Subscriptions**.
2. Create a subscription with Product ID: `open_avrest_premium_monthly`.
3. Add a monthly base plan priced at **$4.00 USD / month** with auto-renewal enabled.
4. Set up **Real-time Developer Notifications (RTDN)** pointing to a Cloud Pub/Sub topic.

## 2. Backend Verification Function (Firebase Cloud Functions v2)
Deploy a trusted Cloud Function using `firebase-admin` and `googleapis` (`androidpublisher` v3) that:
1. Receives either:
   - An authenticated HTTPS callable from the app after Google Play purchase flow completes (`purchaseToken`, `productId`).
   - An RTDN Pub/Sub webhook on renewal, cancellation, pause, grace period, or expiration.
2. Verifies the purchase token directly with Google Play Developer API:
   `androidpublisher.purchases.subscriptionsv2.get({ packageName, token })`
3. Only after Google Play confirms `subscriptionState === 'SUBSCRIPTION_STATE_ACTIVE'` (or grace period / canceled with future `expiryTime`), writes to Firestore using the **Admin SDK**:
   ```ts
   await db.doc(`users/${uid}`).set({
     subscriptionTier: "premium",
     subscriptionStatus: isCanceled ? "canceled" : "active",
     subscriptionProductId: "open_avrest_premium_monthly",
     subscriptionProvider: "google_play",
     subscriptionExpiresAt: admin.firestore.Timestamp.fromDate(new Date(expiryIso)),
     subscriptionAutoRenew: autoRenewing,
     subscriptionUpdatedAt: admin.firestore.FieldValue.serverTimestamp(),
   }, { merge: true });
   ```
4. For renewals that expire or fail payment, update `subscriptionTier: "free"` and `subscriptionStatus: "expired"`.

## 3. Quota & API Security
- **No Gemini API key is inside the APK**: all Gemini requests route through **Firebase AI Logic** attested by **Firebase App Check** (reCAPTCHA Enterprise in release, Debug provider in debug).
- **Server-side 4-image daily Free limit**: enforced inside `firestore.rules` under `/users/{uid}/usage/{YYYY-MM-DD}` (`imageUploadCount <= 4` for Free, `<= 40` for verified Premium, monotonic increment only, `allow delete: if false`).
- **Production Scaling Tips**:
  - Enable **Firebase Blaze** for production Gemini quotas and `gemini-nano-banana-2.1` image generation.
  - Keep Free-tier chats on `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`) and reserve `gemini-4-hydrogen` (`ThinkingLevel.LOW` / `MEDIUM`) for Premium.
  - Configure per-user rate limits in Firebase AI Logic and Cloud Billing budget alerts.
