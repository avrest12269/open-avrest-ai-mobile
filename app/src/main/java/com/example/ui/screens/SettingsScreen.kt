package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AppLanguage
import com.example.data.model.ChatLanguageMode
import com.example.data.model.DailyUsage
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.data.preferences.LocalAppSettings
import com.example.localization.LocalizedStrings
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.ElectricDarkPalette
import com.example.ui.theme.LocalAvrestColors
import com.example.ui.theme.NeonMidnightPalette
import com.example.ui.theme.OledBlackPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: LocalAppSettings,
    userDisplayName: String,
    userEmail: String,
    isGuestSession: Boolean = false,
    isSigningIn: Boolean = false,
    statusMessage: String? = null,
    onClearStatusMessage: () -> Unit = {},
    strings: LocalizedStrings,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectChatLanguageMode: (ChatLanguageMode) -> Unit = {},
    onSelectTheme: (AppThemeMode) -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onToggleVoiceAutoRead: (Boolean) -> Unit,
    onClearAllHistory: () -> Unit,
    onGoogleSignIn: () -> Unit = {},
    onExitGuestMode: () -> Unit = {},
    onSignOut: () -> Unit,
    planTier: PlanTier = PlanTier.FREE,
    planLimits: PlanLimits = PlanLimits.FREE,
    dailyUsage: DailyUsage = DailyUsage(),
    memoryCount: Int = 0,
    onOpenPremium: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val palette = LocalAvrestColors.current
    var showClearConfirm by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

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
                        modifier = Modifier.testTag("settings_back_button"),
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
                        text = strings.settings,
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
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Account Summary Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentGradient),
                            ) {
                                if (isGuestSession) {
                                    Icon(
                                        imageVector = Icons.Rounded.PersonOutline,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp),
                                    )
                                } else {
                                    Text(
                                        text = userDisplayName.firstOrNull()?.uppercase() ?: "A",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isGuestSession) strings.guestModeLabel
                                    else userDisplayName.ifBlank { "Open Avrest User" },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.textPrimary,
                                )
                                val accountSubtext = if (isGuestSession) strings.guestModeLocalDesc else userEmail
                                if (accountSubtext.isNotBlank()) {
                                    Text(
                                        text = accountSubtext,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textSecondary,
                                    )
                                }
                            }
                        }

                        if (isGuestSession) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = onGoogleSignIn,
                                enabled = !isSigningIn,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color.White,
                                    disabledContainerColor = palette.surfaceElevated,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.accentGradient)
                                    .testTag("settings_google_sign_in_button"),
                            ) {
                                if (isSigningIn) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Login,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = strings.signInWithGoogle,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    )
                                }
                            }
                        }
                    }
                }

                // Plan & Usage Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.accentGradient),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenPremium)
                        .testTag("settings_plan_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(palette.accentGradient),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WorkspacePremium,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (planTier == PlanTier.PREMIUM) strings.planPremiumLabel
                                else "${strings.planFreeLabel} → ${strings.planPremiumLabel} (${PlanLimits.PREMIUM_MONTHLY_PRICE_USD})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "${strings.usageChatsLabel}: ${dailyUsage.chatCount}/${planLimits.maxDailyChats} • ${strings.usageImagesLabel}: ${dailyUsage.imageUploadCount}/${planLimits.maxDailyImageUploads}",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.cyanGlow,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = palette.textSecondary,
                        )
                    }
                }

                // Smart AI Memory Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenMemory)
                        .testTag("settings_memory_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = palette.neonPurple,
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.memoryTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "$memoryCount / ${planLimits.maxMemories}",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textMuted,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = palette.textSecondary,
                        )
                    }
                }

                // Language Section
                SettingsSectionHeader(
                    icon = Icons.Rounded.Language,
                    title = strings.languageLabel,
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = settings.appLanguage == lang
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) palette.surfaceElevated else Color.Transparent,
                                border = if (selected) BorderStroke(1.dp, palette.accentGradient) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectLanguage(lang) }
                                    .testTag("language_option_${lang.code}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = lang.nativeLabel,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (selected) palette.textPrimary else palette.textSecondary,
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = palette.cyanGlow,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // AI Response Language Section
                SettingsSectionHeader(
                    icon = Icons.Rounded.AutoAwesome,
                    title = strings.responseModeLabel,
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChatLanguageMode.entries.forEach { mode ->
                            val selected = settings.chatLanguageMode == mode
                            val label = if (mode == ChatLanguageMode.AUTO) {
                                "${strings.autoDetect} (کوردی / AR / EN)"
                            } else {
                                mode.menuLabel
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) palette.surfaceElevated else Color.Transparent,
                                border = if (selected) BorderStroke(1.dp, palette.accentGradient) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectChatLanguageMode(mode) }
                                    .testTag("ai_language_option_${mode.code}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (selected) palette.textPrimary else palette.textSecondary,
                                    )
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = palette.cyanGlow,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Theme Section
                SettingsSectionHeader(
                    icon = Icons.Rounded.Palette,
                    title = strings.themeLabel,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    listOf(
                        Triple(AppThemeMode.OLED_BLACK, strings.themeOledBlack, OledBlackPalette),
                        Triple(AppThemeMode.NEON_MIDNIGHT, strings.themeNeonMidnight, NeonMidnightPalette),
                        Triple(AppThemeMode.ELECTRIC_DARK, strings.themeElectricDark, ElectricDarkPalette),
                    ).forEach { (mode, label, previewPalette) ->
                        val selected = settings.themeMode == mode
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = previewPalette.surface,
                            border = BorderStroke(
                                width = if (selected) 2.dp else 1.dp,
                                brush = if (selected) previewPalette.accentGradient
                                else androidx.compose.ui.graphics.SolidColor(palette.borderSubtle),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onSelectTheme(mode) }
                                .testTag("theme_option_${mode.id}"),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(previewPalette.neonPurple, previewPalette.electricBlue)
                                            )
                                        )
                                        .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = palette.textPrimary,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }

                // Voice Section
                SettingsSectionHeader(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = strings.voiceSection,
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.autoReadReplies,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = strings.autoReadDesc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textMuted,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.voiceAutoReadEnabled,
                            onCheckedChange = onToggleVoiceAutoRead,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = palette.neonPurple,
                            ),
                            modifier = Modifier.testTag("voice_autoread_switch"),
                        )
                    }
                }

                // Privacy & Data Section
                SettingsSectionHeader(
                    icon = Icons.Rounded.Shield,
                    title = strings.privacySection,
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = palette.cyanGlow,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.saveCloudHistory,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.textPrimary,
                                )
                                Text(
                                    text = if (isGuestSession) strings.saveLocalHistoryDesc else strings.saveCloudHistoryDesc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textMuted,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = settings.saveHistoryEnabled,
                                onCheckedChange = onToggleSaveHistory,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = palette.electricBlue,
                                ),
                                modifier = Modifier.testTag("save_history_switch"),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(palette.borderSubtle)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showClearConfirm = true }
                                .padding(horizontal = 16.dp, vertical = 16.dp)
                                .testTag("clear_history_button"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = null,
                                tint = palette.errorColor,
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = strings.clearAllHistory,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.errorColor,
                            )
                        }
                    }
                }

                // Sign Out / Exit Guest Button
                OutlinedButton(
                    onClick = if (isGuestSession) onExitGuestMode else onSignOut,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.textPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag(if (isGuestSession) "exit_guest_mode_button" else "sign_out_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isGuestSession) strings.exitGuestMode else strings.signOut,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = palette.surfaceElevated,
            title = {
                Text(strings.clearHistoryConfirmTitle, color = palette.textPrimary)
            },
            text = {
                Text(
                    text = if (isGuestSession) strings.clearLocalHistoryConfirmBody else strings.clearHistoryConfirmBody,
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllHistory()
                    }
                ) {
                    Text(strings.confirm, color = palette.errorColor)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(strings.cancel, color = palette.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String,
) {
    val palette = LocalAvrestColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.neonPurple,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = palette.neonPurple,
        )
    }
}
