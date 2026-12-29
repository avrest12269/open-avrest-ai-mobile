package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.compose.runtime.withFrameNanos
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppLanguage
import com.example.localization.AppStrings
import com.example.ui.theme.LocalAvrestColors
import com.example.ui.theme.VazirmatnFamily
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope,
) {
    if (!BuildConfig.HAS_GOOGLE_SERVICES || FirebaseApp.getApps(context).isEmpty()) {
        onUnauthenticated()
        return
    }
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        ""
    }
    if (clientId.isBlank()) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
) {
    if (!BuildConfig.HAS_GOOGLE_SERVICES || FirebaseApp.getApps(context).isEmpty()) {
        onAuthError("Firebase configuration (app/google-services.json) is not included in this build.")
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        ""
    }
    if (clientId.isBlank()) {
        onAuthError("Google Sign-In is not configured: add app/google-services.json and rebuild.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Sign in failed")
        }
    }
}

fun signOutUser(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {},
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                try {
                    Firebase.auth.signOut()
                } catch (e: Exception) {
                    Log.w("Auth", "Firebase signOut skipped: ${e.message}")
                }
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun AuthScreen(
    selectedLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit,
    onAuthSuccess: () -> Unit,
    onContinueAsGuest: () -> Unit,
    isFirebaseConfigured: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManagerLazy = remember(context) {
        lazy(LazyThreadSafetyMode.NONE) { CredentialManager.create(context) }
    }
    val strings = AppStrings.forLanguage(selectedLanguage)
    val palette = LocalAvrestColors.current

    var isLoading by remember { mutableStateOf(false) }
    var isAutoChecking by remember { mutableStateOf(isFirebaseConfigured) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isFirebaseConfigured) {
        if (!isFirebaseConfigured) {
            isAutoChecking = false
            return@LaunchedEffect
        }
        withFrameNanos { }
        delay(600L)
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManagerLazy.value,
            onAuthSuccess = {
                isAutoChecking = false
                onAuthSuccess()
            },
            onUnauthenticated = {
                isAutoChecking = false
            },
            scope = scope,
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "authOrb")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orbPulse",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding(),
    ) {
        AsyncImage(
            model = R.drawable.img_avrest_banner_1797442230634,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .alpha(0.45f),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            palette.background.copy(alpha = 0.7f),
                            palette.background,
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top language selector group: Arabic & English kept at the top + 5 Kurdish dialects directly below
            Column(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Existing top language selection panel (Arabic & English)
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = palette.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AppLanguage.nonKurdishLanguages.forEach { lang ->
                            val isSelected = lang == selectedLanguage
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isSelected) palette.accentGradient
                                        else Brush.linearGradient(
                                            listOf(Color.Transparent, Color.Transparent)
                                        )
                                    )
                                    .clickable { onLanguageSelected(lang) }
                                    .padding(horizontal = 10.dp, vertical = 10.dp)
                                    .testTag("auth_language_option_${lang.code}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = lang.shortLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (isSelected) Color.White else palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                // New compact Kurdish dialect selection section directly below the top panel
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val neonSectionBorder = remember(palette.neonPurple, palette.electricBlue) {
                        Brush.linearGradient(
                            colors = listOf(
                                palette.neonPurple.copy(alpha = 0.52f),
                                palette.electricBlue.copy(alpha = 0.48f),
                            )
                        )
                    }
                    val subtleButtonBorder = remember(palette.neonPurple, palette.electricBlue) {
                        Brush.linearGradient(
                            colors = listOf(
                                palette.neonPurple.copy(alpha = 0.28f),
                                palette.electricBlue.copy(alpha = 0.24f),
                            )
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = palette.surface.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, neonSectionBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("kurdish_dialect_section"),
                    ) {
                        Column(
                            modifier = Modifier.padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // Row 1: Sorani (right) & Badini Kurmanji (left)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                KurdishDialectChip(
                                    language = AppLanguage.KURDISH_SORANI,
                                    selected = selectedLanguage == AppLanguage.KURDISH_SORANI,
                                    selectedBrush = palette.accentGradient,
                                    unselectedBorder = subtleButtonBorder,
                                    unselectedBackground = palette.surfaceElevated.copy(alpha = 0.65f),
                                    unselectedTextColor = palette.textPrimary.copy(alpha = 0.88f),
                                    onClick = { onLanguageSelected(AppLanguage.KURDISH_SORANI) },
                                    modifier = Modifier.weight(0.92f),
                                )
                                KurdishDialectChip(
                                    language = AppLanguage.KURDISH_KURMANJI,
                                    selected = selectedLanguage == AppLanguage.KURDISH_KURMANJI,
                                    selectedBrush = palette.accentGradient,
                                    unselectedBorder = subtleButtonBorder,
                                    unselectedBackground = palette.surfaceElevated.copy(alpha = 0.65f),
                                    unselectedTextColor = palette.textPrimary.copy(alpha = 0.88f),
                                    onClick = { onLanguageSelected(AppLanguage.KURDISH_KURMANJI) },
                                    modifier = Modifier.weight(1.08f),
                                )
                            }
                            // Row 2: Hawrami (right) & Zazaki (left)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                KurdishDialectChip(
                                    language = AppLanguage.KURDISH_HAWRAMI,
                                    selected = selectedLanguage == AppLanguage.KURDISH_HAWRAMI,
                                    selectedBrush = palette.accentGradient,
                                    unselectedBorder = subtleButtonBorder,
                                    unselectedBackground = palette.surfaceElevated.copy(alpha = 0.65f),
                                    unselectedTextColor = palette.textPrimary.copy(alpha = 0.88f),
                                    onClick = { onLanguageSelected(AppLanguage.KURDISH_HAWRAMI) },
                                    modifier = Modifier.weight(1f),
                                )
                                KurdishDialectChip(
                                    language = AppLanguage.KURDISH_ZAZAKI,
                                    selected = selectedLanguage == AppLanguage.KURDISH_ZAZAKI,
                                    selectedBrush = palette.accentGradient,
                                    unselectedBorder = subtleButtonBorder,
                                    unselectedBackground = palette.surfaceElevated.copy(alpha = 0.65f),
                                    unselectedTextColor = palette.textPrimary.copy(alpha = 0.88f),
                                    onClick = { onLanguageSelected(AppLanguage.KURDISH_ZAZAKI) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            // Row 3: Laki centered for a visually balanced 2 + 2 + 1 grid
                            KurdishDialectChip(
                                language = AppLanguage.KURDISH_LAKI,
                                selected = selectedLanguage == AppLanguage.KURDISH_LAKI,
                                selectedBrush = palette.accentGradient,
                                unselectedBorder = subtleButtonBorder,
                                unselectedBackground = palette.surfaceElevated.copy(alpha = 0.65f),
                                unselectedTextColor = palette.textPrimary.copy(alpha = 0.88f),
                                onClick = { onLanguageSelected(AppLanguage.KURDISH_LAKI) },
                                modifier = Modifier
                                    .fillMaxWidth(0.56f)
                                    .widthIn(min = 148.dp),
                            )
                        }
                    }
                }
            }

            // Center hero emblem & copy
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.widthIn(max = 480.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(136.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(124.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        palette.neonPurple.copy(alpha = 0.45f),
                                        palette.electricBlue.copy(alpha = 0.2f),
                                        Color.Transparent,
                                    )
                                )
                            )
                    )
                    AsyncImage(
                        model = R.drawable.ic_avrest_emblem_1797442229923,
                        contentDescription = strings.appName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .border(
                                width = 1.5.dp,
                                brush = palette.accentGradient,
                                shape = RoundedCornerShape(26.dp),
                            ),
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = strings.signInTitle,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = strings.tagline,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.cyanGlow,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = strings.signInSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            // Bottom Google Sign-In CTA
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .padding(bottom = 12.dp),
            ) {
                if (errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.errorColor.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            palette.errorColor.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.errorColor,
                            modifier = Modifier.padding(14.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                Button(
                    onClick = {
                        errorMessage = null
                        isLoading = true
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManagerLazy.value,
                            onAuthSuccess = {
                                isLoading = false
                                onAuthSuccess()
                            },
                            onAuthError = { msg ->
                                isLoading = false
                                errorMessage = msg
                            },
                            scope = scope,
                            onAuthCancelled = {
                                isLoading = false
                            },
                        )
                    },
                    enabled = !isLoading && !isAutoChecking,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = Color.White,
                        disabledContainerColor = palette.surfaceElevated,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.accentGradient)
                        .testTag("google_sign_in_button"),
                ) {
                    if (isLoading || isAutoChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Login,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = strings.signInWithGoogle,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedButton(
                    onClick = onContinueAsGuest,
                    enabled = !isLoading,
                    shape = RoundedCornerShape(18.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, palette.borderAccent.copy(alpha = 0.7f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = palette.surface.copy(alpha = 0.85f),
                        contentColor = palette.textPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("continue_as_guest_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonOutline,
                        contentDescription = null,
                        tint = palette.cyanGlow,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = strings.continueAsGuest,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = strings.guestModeLocalDesc,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textMuted,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.neonPurple,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Powered by Avrest",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun KurdishDialectChip(
    language: AppLanguage,
    selected: Boolean,
    selectedBrush: Brush,
    unselectedBorder: Brush,
    unselectedBackground: Color,
    unselectedTextColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = language.dialectLabel ?: language.shortLabel
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(
                if (selected) selectedBrush
                else Brush.linearGradient(listOf(unselectedBackground, unselectedBackground))
            )
            .border(
                width = if (selected) 1.2.dp else 1.dp,
                brush = if (selected) selectedBrush else unselectedBorder,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag("auth_language_option_${language.code}"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = VazirmatnFamily,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) Color.White else unselectedTextColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
