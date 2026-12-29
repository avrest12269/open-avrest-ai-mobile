package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.ai.DocumentAttachment
import com.example.data.model.AiToolMode
import com.example.data.model.AppLanguage
import com.example.data.model.DailyUsage
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.localization.AppStrings
import com.example.localization.LocalizedStrings
import com.example.ui.components.AssistantChatBubble
import com.example.ui.components.AvrestEmblemLogo
import com.example.ui.components.ChatSidebarContent
import com.example.ui.components.GeneratingImageBubble
import com.example.ui.components.ModernMessageInputBar
import com.example.ui.components.StreamingAssistantBubble
import com.example.ui.components.UserChatBubble
import com.example.ui.theme.LocalAvrestColors
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.VazirmatnFamily
import com.example.ui.theme.containsRtlScript
import com.example.ui.viewmodel.ChatViewModel
import com.example.voice.VoiceListenState
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    isSigningIn: Boolean = false,
    onGoogleSignIn: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenPremium: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalAvrestColors.current

    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val messages by viewModel.messagesState.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val isGeneratingImage by viewModel.isGeneratingImage.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val pendingDocument by viewModel.pendingDocument.collectAsStateWithLifecycle()
    val activeToolMode by viewModel.activeToolMode.collectAsStateWithLifecycle()
    val translateTargetLanguage by viewModel.translateTargetLanguage.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val speakingMessageId by viewModel.speakingMessageId.collectAsStateWithLifecycle()
    val voiceListenState by viewModel.voiceListenState.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val planTier by viewModel.planTier.collectAsStateWithLifecycle()
    val planLimits by viewModel.planLimits.collectAsStateWithLifecycle()
    val dailyUsage by viewModel.dailyUsage.collectAsStateWithLifecycle()
    val upgradePrompt by viewModel.upgradePrompt.collectAsStateWithLifecycle()

    val strings = remember(settings.appLanguage) { AppStrings.forLanguage(settings.appLanguage) }
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let { viewModel.attachImage(it) } },
    )

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let {
                val mime = context.contentResolver.getType(it)
                viewModel.attachDocument(it, mime)
            }
        },
    )

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                viewModel.startVoiceInput()
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar(strings.micPermissionNeeded)
                }
            }
        },
    )

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(voiceListenState) {
        val err = voiceListenState as? VoiceListenState.Error
        if (err != null) {
            snackbarHostState.showSnackbar(err.message)
            viewModel.clearVoiceError()
        }
    }

    val sidebarContent: @Composable () -> Unit = {
        ChatSidebarContent(
            conversationsState = conversationsState,
            activeConversationId = activeConversationId,
            searchQuery = searchQuery,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onNewChat = {
                viewModel.startNewChat()
                scope.launch { drawerState.close() }
            },
            onSelectConversation = { id ->
                viewModel.selectConversation(id)
                scope.launch { drawerState.close() }
            },
            onRenameConversation = viewModel::renameConversation,
            onTogglePin = viewModel::togglePinConversation,
            onDeleteConversation = viewModel::deleteConversation,
            onOpenSettings = {
                scope.launch { drawerState.close() }
                onOpenSettings()
            },
            onOpenPremium = {
                scope.launch { drawerState.close() }
                onOpenPremium()
            },
            onOpenMemory = {
                scope.launch { drawerState.close() }
                onOpenMemory()
            },
            planTier = planTier,
            userDisplayName = viewModel.userDisplayName,
            userEmail = viewModel.userEmail,
            isGuestSession = viewModel.isGuestSession,
            isSigningIn = isSigningIn,
            onGoogleSignIn = {
                scope.launch { drawerState.close() }
                onGoogleSignIn()
            },
            strings = strings,
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 840.dp

        val mainChatArea: @Composable () -> Unit = {
            MainChatScaffold(
                showMenuButton = !isWideScreen,
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onNewChat = viewModel::startNewChat,
                onOpenSettings = onOpenSettings,
                onOpenPremium = onOpenPremium,
                planTier = planTier,
                planLimits = planLimits,
                dailyUsage = dailyUsage,
                saveHistoryEnabled = settings.saveHistoryEnabled,
                messages = messages,
                isGenerating = isGenerating,
                isGeneratingImage = isGeneratingImage,
                streamingReply = streamingReply,
                chatError = chatError,
                onRetryError = viewModel::retryLastError,
                onDismissError = viewModel::clearError,
                speakingMessageId = speakingMessageId,
                onToggleSpeak = viewModel::toggleSpeakMessage,
                onRegenerate = viewModel::regenerateLastResponse,
                composerText = composerText,
                onComposerTextChange = viewModel::updateComposerText,
                pendingAttachment = pendingAttachment,
                onRemoveAttachment = viewModel::clearPendingImage,
                onPickImage = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                pendingDocument = pendingDocument,
                onRemoveDocument = viewModel::clearPendingDocument,
                onPickPdf = {
                    documentPickerLauncher.launch(arrayOf("application/pdf", "text/plain"))
                },
                activeToolMode = activeToolMode,
                onSelectToolMode = viewModel::selectToolMode,
                isImageGenLocked = planLimits.maxDailyImageGenerations <= 0,
                translateTargetLanguage = translateTargetLanguage,
                onSelectTranslateTarget = viewModel::selectTranslateTarget,
                voiceListenState = voiceListenState,
                onStartVoice = {
                    if (!viewModel.isSpeechAvailable()) {
                        scope.launch { snackbarHostState.showSnackbar(strings.speechUnavailable) }
                    } else {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) {
                            viewModel.startVoiceInput()
                        } else {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                onStopVoice = viewModel::stopVoiceInput,
                onCancelVoice = viewModel::cancelVoiceInput,
                chatLanguageMode = settings.chatLanguageMode,
                onChangeChatLanguageMode = viewModel::updateChatLanguageMode,
                onSend = { viewModel.sendMessage() },
                onSendStarter = { prompt -> viewModel.sendMessage(prompt) },
                onStopGenerating = viewModel::stopGenerating,
                snackbarHostState = snackbarHostState,
                strings = strings,
            )
        }

        if (isWideScreen) {
            PermanentNavigationDrawer(
                drawerContent = {
                    PermanentDrawerSheet(
                        drawerContainerColor = palette.sidebarBackground,
                        modifier = Modifier.width(300.dp),
                    ) {
                        sidebarContent()
                    }
                },
            ) {
                mainChatArea()
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = palette.sidebarBackground,
                        modifier = Modifier.widthIn(max = 310.dp),
                    ) {
                        sidebarContent()
                    }
                },
            ) {
                mainChatArea()
            }
        }
    }

    upgradePrompt?.let { prompt ->
        val bodyText = when (prompt.quotaType) {
            "image" -> strings.quotaImageLimitBody
            "chat" -> strings.quotaChatLimitBody
            "pdf" -> strings.quotaPdfLimitBody
            "image_gen" -> strings.quotaImageGenLockedBody
            "memory" -> strings.quotaMemoryLimitBody
            else -> strings.quotaChatLimitBody
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissUpgradePrompt,
            containerColor = palette.surfaceElevated,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WorkspacePremium,
                    contentDescription = null,
                    tint = palette.cyanGlow,
                )
            },
            title = { Text(strings.quotaLimitTitle, color = palette.textPrimary) },
            text = { Text(bodyText, color = palette.textSecondary) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.dismissUpgradePrompt()
                        onOpenPremium()
                    },
                ) {
                    Text(
                        text = "${strings.upgradeToPremium} (${PlanLimits.PREMIUM_MONTHLY_PRICE_USD})",
                        color = palette.cyanGlow,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissUpgradePrompt) {
                    Text(strings.close, color = palette.textMuted)
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainChatScaffold(
    showMenuButton: Boolean,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPremium: () -> Unit,
    planTier: PlanTier,
    planLimits: PlanLimits,
    dailyUsage: DailyUsage,
    saveHistoryEnabled: Boolean,
    messages: List<com.example.data.model.ChatMessage>,
    isGenerating: Boolean,
    isGeneratingImage: Boolean,
    streamingReply: String?,
    chatError: String?,
    onRetryError: () -> Unit,
    onDismissError: () -> Unit,
    speakingMessageId: String?,
    onToggleSpeak: (String, String, String) -> Unit,
    onRegenerate: () -> Unit,
    composerText: String,
    onComposerTextChange: (String) -> Unit,
    pendingAttachment: com.example.ui.viewmodel.PendingAttachment?,
    onRemoveAttachment: () -> Unit,
    onPickImage: () -> Unit,
    pendingDocument: DocumentAttachment?,
    onRemoveDocument: () -> Unit,
    onPickPdf: () -> Unit,
    activeToolMode: AiToolMode,
    onSelectToolMode: (AiToolMode) -> Unit,
    isImageGenLocked: Boolean,
    translateTargetLanguage: AppLanguage,
    onSelectTranslateTarget: (AppLanguage) -> Unit,
    voiceListenState: VoiceListenState,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    chatLanguageMode: com.example.data.model.ChatLanguageMode,
    onChangeChatLanguageMode: (com.example.data.model.ChatLanguageMode) -> Unit,
    onSend: () -> Unit,
    onSendStarter: (String) -> Unit,
    onStopGenerating: () -> Unit,
    snackbarHostState: SnackbarHostState,
    strings: LocalizedStrings,
) {
    val palette = LocalAvrestColors.current
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, streamingReply?.length) {
        val total = messages.size + (if (isGenerating && streamingReply != null) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Scaffold(
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background.copy(alpha = 0.95f),
                    titleContentColor = palette.textPrimary,
                ),
                navigationIcon = {
                    if (showMenuButton) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("open_sidebar_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = strings.chatHistory,
                                tint = palette.textPrimary,
                            )
                        }
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AvrestEmblemLogo(size = 26.dp)
                        Text(
                            text = strings.appName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    val imgLeft = (planLimits.maxDailyImageUploads - dailyUsage.imageUploadCount.toInt()).coerceAtLeast(0)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (planTier == PlanTier.PREMIUM) palette.cyanGlow.copy(alpha = 0.16f) else palette.neonPurple.copy(alpha = 0.18f),
                        border = BorderStroke(
                            1.dp,
                            if (planTier == PlanTier.PREMIUM) palette.cyanGlow.copy(alpha = 0.55f) else palette.neonPurple.copy(alpha = 0.55f),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenPremium)
                            .testTag("topbar_plan_pill"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WorkspacePremium,
                                contentDescription = strings.planPremiumLabel,
                                tint = if (planTier == PlanTier.PREMIUM) palette.cyanGlow else palette.neonPurple,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = if (planTier == PlanTier.PREMIUM) strings.planPremiumLabel else "${strings.planFreeLabel} • $imgLeft",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = palette.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                    if (!saveHistoryEnabled) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = strings.privateSessionBadge,
                            tint = palette.neonPurple,
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onNewChat,
                        modifier = Modifier.testTag("topbar_new_chat_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddComment,
                            contentDescription = strings.newChat,
                            tint = palette.cyanGlow,
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("topbar_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = strings.settings,
                            tint = palette.textSecondary,
                        )
                    }
                },
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!saveHistoryEnabled) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = palette.neonPurple.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, palette.neonPurple.copy(alpha = 0.4f)),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = palette.neonPurple,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.privateSessionBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary,
                        )
                    }
                }
            }

            // Main message stream or welcome empty state
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
            ) {
                if (messages.isEmpty() && !isGenerating) {
                    WelcomeEmptyState(
                        strings = strings,
                        onSelectPrompt = onSendStarter,
                    )
                } else {
                    val lastModelIndex = messages.indexOfLast { it.role == "model" }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = messages,
                            key = { index, msg -> msg.id.ifBlank { "local_$index" } },
                        ) { index, msg ->
                            if (msg.role == "user") {
                                UserChatBubble(message = msg, strings = strings)
                            } else {
                                AssistantChatBubble(
                                    message = msg,
                                    isLastAssistantMessage = index == lastModelIndex && !isGenerating,
                                    isSpeaking = speakingMessageId == msg.id,
                                    strings = strings,
                                    onToggleSpeak = { onToggleSpeak(msg.id, msg.text, msg.languageHint) },
                                    onRegenerate = onRegenerate,
                                )
                            }
                        }

                        if (isGeneratingImage) {
                            item(key = "generating_image_bubble") {
                                GeneratingImageBubble(strings = strings)
                            }
                        } else if (isGenerating && streamingReply != null) {
                            item(key = "streaming_bubble") {
                                StreamingAssistantBubble(
                                    streamingText = streamingReply,
                                    strings = strings,
                                )
                            }
                        }
                    }
                }
            }

            // Error Banner
            AnimatedVisibility(
                visible = chatError != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.errorColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, palette.errorColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 820.dp)
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = palette.errorColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = chatError.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = onRetryError) {
                            Text(strings.retry, color = palette.cyanGlow)
                        }
                        TextButton(onClick = onDismissError) {
                            Text(strings.cancel, color = palette.textMuted)
                        }
                    }
                }
            }

            // Modern Floating Input Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 820.dp),
            ) {
                ModernMessageInputBar(
                    text = composerText,
                    onTextChange = onComposerTextChange,
                    pendingAttachment = pendingAttachment,
                    onRemoveAttachment = onRemoveAttachment,
                    onPickImage = onPickImage,
                    pendingDocument = pendingDocument,
                    onRemoveDocument = onRemoveDocument,
                    onPickPdf = onPickPdf,
                    activeToolMode = activeToolMode,
                    onSelectToolMode = onSelectToolMode,
                    isImageGenLocked = isImageGenLocked,
                    translateTargetLanguage = translateTargetLanguage,
                    onSelectTranslateTarget = onSelectTranslateTarget,
                    voiceListenState = voiceListenState,
                    onStartVoice = onStartVoice,
                    onStopVoice = onStopVoice,
                    onCancelVoice = onCancelVoice,
                    chatLanguageMode = chatLanguageMode,
                    onChangeChatLanguageMode = onChangeChatLanguageMode,
                    isGenerating = isGenerating,
                    onSend = onSend,
                    onStopGenerating = onStopGenerating,
                    strings = strings,
                )
            }
        }
    }
}

@Composable
private fun WelcomeEmptyState(
    strings: LocalizedStrings,
    onSelectPrompt: (String) -> Unit,
) {
    val palette = LocalAvrestColors.current

    Box(modifier = Modifier.fillMaxSize()) {
        coil.compose.AsyncImage(
            model = R.drawable.img_avrest_banner_1797442230634,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .alpha(0.32f),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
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
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AvrestEmblemLogo(size = 76.dp, animatedGlow = true)

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = strings.welcomeHeading,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = strings.welcomeSubheading,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp),
            )

            Spacer(modifier = Modifier.height(28.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.widthIn(max = 520.dp),
            ) {
                strings.starterPrompts.forEachIndexed { idx, (label, prompt) ->
                    val isRtlPrompt = containsRtlScript(label)
                    val font = if (isRtlPrompt) VazirmatnFamily else PlusJakartaSansFamily
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.surfaceElevated.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onSelectPrompt(prompt) }
                            .testTag("starter_prompt_$idx"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (idx % 2 == 0) palette.neonPurple else palette.cyanGlow,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = font,
                                    fontWeight = FontWeight.Medium,
                                    textDirection = if (isRtlPrompt) TextDirection.Rtl else TextDirection.Ltr,
                                ),
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
