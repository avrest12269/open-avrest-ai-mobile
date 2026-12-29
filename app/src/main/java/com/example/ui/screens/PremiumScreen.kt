package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.billing.SubscriptionManager
import com.example.billing.SubscriptionStatusUi
import com.example.data.model.DailyUsage
import com.example.data.model.PlanLimits
import com.example.localization.LocalizedStrings
import com.example.ui.components.AvrestEmblemLogo
import com.example.ui.theme.LocalAvrestColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PremiumScreen(
    subscriptionStatus: SubscriptionStatusUi,
    planLimits: PlanLimits,
    dailyUsage: DailyUsage,
    isGuestSession: Boolean,
    isRefreshingPlan: Boolean,
    statusMessage: String?,
    onClearStatusMessage: () -> Unit,
    onRefreshPlan: () -> Unit,
    onGoogleSignIn: () -> Unit,
    strings: LocalizedStrings,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val palette = LocalAvrestColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showBillingDialog by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            onClearStatusMessage()
        }
    }

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.textPrimary,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("premium_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = strings.back,
                            tint = palette.textPrimary,
                        )
                    }
                },
                title = {
                    Text(
                        text = strings.planPremiumLabel,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Hero Plan Card
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.5.dp, palette.accentGradient),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(palette.accentGradient),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WorkspacePremium,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(34.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = strings.premiumHeadline,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = strings.premiumSubheadline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.borderAccent.copy(alpha = 0.7f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = PlanLimits.PREMIUM_MONTHLY_PRICE_USD,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                                    color = palette.cyanGlow,
                                )
                                Text(
                                    text = strings.monthlyPriceLabel.removePrefix(PlanLimits.PREMIUM_MONTHLY_PRICE_USD).trim(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textSecondary,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Current verified status badge
                        val (badgeText, badgeColor) = when (subscriptionStatus) {
                            is SubscriptionStatusUi.ActivePremium -> {
                                val exp = SubscriptionManager.formatExpiryDate(subscriptionStatus.expiresAtMillis)
                                val label = if (exp.isNotBlank()) "${strings.planActiveLabel} ($exp)" else strings.planActiveLabel
                                label to palette.successColor
                            }
                            is SubscriptionStatusUi.CanceledGracePeriod -> {
                                val exp = SubscriptionManager.formatExpiryDate(subscriptionStatus.expiresAtMillis)
                                val label = if (exp.isNotBlank()) "${strings.planCanceledGraceLabel} ($exp)" else strings.planCanceledGraceLabel
                                label to palette.cyanGlow
                            }
                            is SubscriptionStatusUi.ExpiredOrPastDue ->
                                "${strings.planFreeLabel} (${subscriptionStatus.status})" to palette.errorColor
                            SubscriptionStatusUi.Free ->
                                strings.planFreeLabel to palette.neonPurple
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badgeColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = badgeColor,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        if (subscriptionStatus.isActivePremium) {
                            Button(
                                onClick = { SubscriptionManager.openGooglePlaySubscriptions(context) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.surface,
                                    contentColor = palette.textPrimary,
                                ),
                                border = BorderStroke(1.dp, palette.borderAccent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("manage_subscription_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = strings.manageSubscription,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (isGuestSession) {
                                        onGoogleSignIn()
                                    } else {
                                        showBillingDialog = true
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.accentGradient)
                                    .testTag("subscribe_premium_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isGuestSession) strings.signInWithGoogle
                                    else "${strings.upgradeToPremium} • ${PlanLimits.PREMIUM_MONTHLY_PRICE_USD}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            }
                            if (isGuestSession) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = strings.signInRequiredForBilling,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = onRefreshPlan,
                            enabled = !isRefreshingPlan,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("refresh_plan_status_button"),
                        ) {
                            if (isRefreshingPlan) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = palette.cyanGlow,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = palette.cyanGlow,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = strings.refreshPlanStatus,
                                color = palette.textPrimary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                // Today's Usage Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = strings.todaysUsageTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary,
                        )
                        UsageMeterRow(
                            label = strings.usageChatsLabel,
                            used = dailyUsage.chatCount.toInt(),
                            max = planLimits.maxDailyChats,
                            accentColor = palette.electricBlue,
                        )
                        UsageMeterRow(
                            label = strings.usageImagesLabel,
                            used = dailyUsage.imageUploadCount.toInt(),
                            max = planLimits.maxDailyImageUploads,
                            accentColor = palette.neonPurple,
                        )
                        UsageMeterRow(
                            label = strings.usagePdfsLabel,
                            used = dailyUsage.pdfAnalysisCount.toInt(),
                            max = planLimits.maxDailyPdfAnalyses,
                            accentColor = palette.cyanGlow,
                        )
                        UsageMeterRow(
                            label = strings.usageImageGenLabel,
                            used = dailyUsage.imageGenCount.toInt(),
                            max = planLimits.maxDailyImageGenerations,
                            accentColor = palette.successColor,
                            lockedLabel = strings.lockedLabel,
                        )
                    }
                }

                // Free vs Premium Comparison Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "",
                                modifier = Modifier.weight(1.4f),
                            )
                            Text(
                                text = strings.planFreeLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = strings.planPremiumLabel,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = palette.cyanGlow,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = palette.borderSubtle)

                        ComparisonRow(
                            label = strings.featureDailyChats,
                            freeValue = "${PlanLimits.FREE.maxDailyChats}/d",
                            premiumValue = "${PlanLimits.PREMIUM.maxDailyChats}/d",
                        )
                        ComparisonRow(
                            label = strings.featureImageUploads,
                            freeValue = "${PlanLimits.FREE.maxDailyImageUploads}/d",
                            premiumValue = "${PlanLimits.PREMIUM.maxDailyImageUploads}/d",
                        )
                        ComparisonRow(
                            label = strings.featurePdfAnalysis,
                            freeValue = "${PlanLimits.FREE.maxDailyPdfAnalyses}/d",
                            premiumValue = "${PlanLimits.PREMIUM.maxDailyPdfAnalyses}/d",
                        )
                        ComparisonRow(
                            label = strings.featureImageGen,
                            freeValue = strings.lockedLabel,
                            premiumValue = "${PlanLimits.PREMIUM.maxDailyImageGenerations}/d",
                        )
                        ComparisonRow(
                            label = strings.featureAiModels,
                            freeValue = strings.modelFlashLabel,
                            premiumValue = strings.modelAdvancedLabel,
                        )
                        ComparisonRow(
                            label = strings.featureDeepReasoning,
                            freeValue = "—",
                            premiumValue = strings.includedLabel,
                        )
                        ComparisonRow(
                            label = strings.featureSmartMemory,
                            freeValue = "${PlanLimits.FREE.maxMemories}",
                            premiumValue = "${PlanLimits.PREMIUM.maxMemories}",
                        )
                        ComparisonRow(
                            label = strings.featureAds,
                            freeValue = strings.adsShownLabel,
                            premiumValue = strings.noAdsLabel,
                            showDivider = false,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AvrestEmblemLogo(size = 18.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Powered by Avrest",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted,
                    )
                }
            }
        }
    }

    if (showBillingDialog) {
        AlertDialog(
            onDismissRequest = { showBillingDialog = false },
            containerColor = palette.surfaceElevated,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = palette.cyanGlow,
                )
            },
            title = {
                Text(
                    text = strings.billingDialogTitle,
                    color = palette.textPrimary,
                )
            },
            text = {
                Text(
                    text = strings.billingDialogBody,
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBillingDialog = false
                        SubscriptionManager.openGooglePlaySubscriptions(context)
                    },
                ) {
                    Text(strings.openPlaySubscriptions, color = palette.cyanGlow)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBillingDialog = false }) {
                    Text(strings.close, color = palette.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun UsageMeterRow(
    label: String,
    used: Int,
    max: Int,
    accentColor: Color,
    lockedLabel: String? = null,
) {
    val palette = LocalAvrestColors.current
    val progress = if (max <= 0) 0f else (used.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    val isExhausted = max > 0 && used >= max

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
            )
            if (max <= 0 && lockedLabel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = palette.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = lockedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textMuted,
                    )
                }
            } else {
                Text(
                    text = "$used / $max",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (isExhausted) palette.errorColor else palette.textPrimary,
                )
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            color = if (isExhausted) palette.errorColor else accentColor,
            trackColor = palette.surfaceElevated,
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(50)),
        )
    }
}

@Composable
private fun ComparisonRow(
    label: String,
    freeValue: String,
    premiumValue: String,
    showDivider: Boolean = true,
) {
    val palette = LocalAvrestColors.current
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textPrimary,
                modifier = Modifier.weight(1.4f),
            )
            Text(
                text = freeValue,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = palette.cyanGlow,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = premiumValue,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.cyanGlow,
                    textAlign = TextAlign.Center,
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(color = palette.borderSubtle.copy(alpha = 0.6f))
        }
    }
}
