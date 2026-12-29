package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.GeminiAssistantService
import com.example.data.model.ChatLanguageMode
import com.example.data.preferences.UserPreferencesStore
import com.example.data.repository.ChatRepository
import com.example.data.repository.GUEST_USER_ID
import com.example.data.repository.GuestChatRepository
import com.example.firebase.configureAppCheck
import com.example.localization.AppStrings
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.auth.signOutUser
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.PremiumScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.OledBlackPalette
import com.example.ui.theme.OpenAvrestTheme
import com.example.ui.viewmodel.ChatViewModel
import com.example.voice.VoiceManager
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        setContent {
            OpenAvrestAppRoot()
        }
    }
}

@Composable
private fun OpenAvrestAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferencesStore = remember(context) { UserPreferencesStore(context.applicationContext) }
    val localSettingsState by preferencesStore.settings.collectAsStateWithLifecycle(
        initialValue = null
    )

    val isFirebaseConfigured = remember(context) {
        BuildConfig.HAS_GOOGLE_SERVICES && FirebaseApp.getApps(context).isNotEmpty()
    }

    var currentUser by remember { mutableStateOf<FirebaseUser?>(null) }
    var isAuthReady by remember { mutableStateOf(!isFirebaseConfigured) }

    LaunchedEffect(isFirebaseConfigured) {
        if (!isFirebaseConfigured) {
            isAuthReady = true
            return@LaunchedEffect
        }
        // Let the very first frame commit immediately so SurfaceSyncGroup never times out on Firebase IPC.
        withFrameNanos { }
        currentUser = Firebase.auth.currentUser
        isAuthReady = true
    }

    DisposableEffect(isFirebaseConfigured, isAuthReady) {
        if (!isFirebaseConfigured || !isAuthReady) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    val settings = localSettingsState
    if (settings == null || !isAuthReady) {
        Box(modifier = Modifier.fillMaxSize().background(OledBlackPalette.background))
        return
    }

    OpenAvrestTheme(
        themeMode = settings.themeMode,
        isRtl = settings.appLanguage.isRtl,
    ) {
        val user = currentUser
        when {
            user != null && isFirebaseConfigured -> {
                val uid = user.uid
                key(uid) {
                    AppSessionContent(
                        currentUserId = uid,
                        isGuestSession = false,
                        userDisplayName = user.displayName.orEmpty(),
                        userEmail = user.email.orEmpty(),
                        preferencesStore = preferencesStore,
                        onSignedInFromGuest = {},
                        onSignedOut = {
                            scope.launch { preferencesStore.setGuestMode(false) }
                            currentUser = null
                        },
                    )
                }
            }

            settings.isGuestMode -> {
                key(GUEST_USER_ID) {
                    AppSessionContent(
                        currentUserId = GUEST_USER_ID,
                        isGuestSession = true,
                        userDisplayName = "",
                        userEmail = "",
                        preferencesStore = preferencesStore,
                        onSignedInFromGuest = {
                            scope.launch { preferencesStore.setGuestMode(false) }
                            if (isFirebaseConfigured) {
                                currentUser = Firebase.auth.currentUser
                            }
                        },
                        onSignedOut = {
                            scope.launch { preferencesStore.setGuestMode(false) }
                        },
                    )
                }
            }

            else -> {
                AuthScreen(
                    selectedLanguage = settings.appLanguage,
                    onLanguageSelected = { lang ->
                        scope.launch {
                            preferencesStore.setAppLanguage(lang)
                            val mappedMode = ChatLanguageMode.fromCode(lang.code)
                            if (mappedMode != ChatLanguageMode.AUTO) {
                                preferencesStore.setChatLanguageMode(mappedMode)
                            }
                        }
                    },
                    onAuthSuccess = {
                        scope.launch { preferencesStore.setGuestMode(false) }
                        if (isFirebaseConfigured) {
                            currentUser = Firebase.auth.currentUser
                        }
                    },
                    onContinueAsGuest = {
                        scope.launch { preferencesStore.setGuestMode(true) }
                    },
                    isFirebaseConfigured = isFirebaseConfigured,
                )
            }
        }
    }
}

@Composable
private fun AppSessionContent(
    currentUserId: String,
    isGuestSession: Boolean,
    userDisplayName: String,
    userEmail: String,
    preferencesStore: UserPreferencesStore,
    onSignedInFromGuest: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManagerLazy = remember(context) {
        lazy(LazyThreadSafetyMode.NONE) { CredentialManager.create(context) }
    }

    val viewModel: ChatViewModel = viewModel(
        key = "$currentUserId:$isGuestSession",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repository = if (isGuestSession) {
                    GuestChatRepository(appContext = app, preferencesStore = preferencesStore)
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    ChatRepository(db = db, appContext = app)
                }
                ChatViewModel(
                    currentUserId = currentUserId,
                    isGuestSession = isGuestSession,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail,
                    repository = repository,
                    geminiService = GeminiAssistantService(appContext = app),
                    preferencesStore = preferencesStore,
                    voiceManager = VoiceManager(app),
                )
            }
        },
    )

    var showSettings by rememberSaveable(currentUserId, isGuestSession) { mutableStateOf(false) }
    var showPremium by rememberSaveable(currentUserId, isGuestSession) { mutableStateOf(false) }
    var showMemory by rememberSaveable(currentUserId, isGuestSession) { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val subscriptionStatus by viewModel.subscriptionStatus.collectAsStateWithLifecycle()
    val planTier by viewModel.planTier.collectAsStateWithLifecycle()
    val planLimits by viewModel.planLimits.collectAsStateWithLifecycle()
    val dailyUsage by viewModel.dailyUsage.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val isRefreshingPlan by viewModel.isRefreshingPlan.collectAsStateWithLifecycle()
    val strings = remember(settings.appLanguage) { AppStrings.forLanguage(settings.appLanguage) }

    val triggerGoogleSignIn: () -> Unit = {
        if (!isSigningIn) {
            isSigningIn = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManagerLazy.value,
                onAuthSuccess = {
                    isSigningIn = false
                    showSettings = false
                    showPremium = false
                    showMemory = false
                    onSignedInFromGuest()
                },
                onAuthError = { msg ->
                    isSigningIn = false
                    viewModel.showStatusMessage(msg)
                },
                scope = scope,
                onAuthCancelled = {
                    isSigningIn = false
                },
            )
        }
    }

    when {
        showPremium -> {
            PremiumScreen(
                subscriptionStatus = subscriptionStatus,
                planLimits = planLimits,
                dailyUsage = dailyUsage,
                isGuestSession = isGuestSession,
                isRefreshingPlan = isRefreshingPlan,
                statusMessage = statusMessage,
                onClearStatusMessage = viewModel::clearStatusMessage,
                onRefreshPlan = viewModel::refreshSubscriptionStatus,
                onGoogleSignIn = triggerGoogleSignIn,
                strings = strings,
                onBack = { showPremium = false },
            )
        }

        showMemory -> {
            MemoryScreen(
                memories = memories,
                planLimits = planLimits,
                strings = strings,
                onAddMemory = viewModel::addMemory,
                onToggleMemory = viewModel::toggleMemory,
                onDeleteMemory = viewModel::deleteMemory,
                onOpenPremium = {
                    showMemory = false
                    showPremium = true
                },
                onBack = { showMemory = false },
            )
        }

        showSettings -> {
            SettingsScreen(
                settings = settings,
                userDisplayName = userDisplayName,
                userEmail = userEmail,
                isGuestSession = isGuestSession,
                isSigningIn = isSigningIn,
                statusMessage = statusMessage,
                onClearStatusMessage = viewModel::clearStatusMessage,
                strings = strings,
                onSelectLanguage = viewModel::updateAppLanguage,
                onSelectChatLanguageMode = viewModel::updateChatLanguageMode,
                onSelectTheme = viewModel::updateThemeMode,
                onToggleSaveHistory = viewModel::updateSaveHistory,
                onToggleVoiceAutoRead = viewModel::updateVoiceAutoRead,
                onClearAllHistory = viewModel::clearAllHistory,
                onGoogleSignIn = triggerGoogleSignIn,
                onExitGuestMode = {
                    showSettings = false
                    onSignedOut()
                },
                onSignOut = {
                    signOutUser(
                        credentialManager = credentialManagerLazy.value,
                        scope = scope,
                        onSignOutComplete = {
                            showSettings = false
                            onSignedOut()
                        },
                    )
                },
                planTier = planTier,
                planLimits = planLimits,
                dailyUsage = dailyUsage,
                memoryCount = memories.size,
                onOpenPremium = {
                    showSettings = false
                    showPremium = true
                },
                onOpenMemory = {
                    showSettings = false
                    showMemory = true
                },
                onBack = { showSettings = false },
            )
        }

        else -> {
            ChatScreen(
                viewModel = viewModel,
                isSigningIn = isSigningIn,
                onGoogleSignIn = triggerGoogleSignIn,
                onOpenSettings = { showSettings = true },
                onOpenPremium = { showPremium = true },
                onOpenMemory = { showMemory = true },
            )
        }
    }
}
