package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.GeminiAssistantService
import com.example.data.preferences.LocalAppSettings
import com.example.data.preferences.UserPreferencesStore
import com.example.data.repository.ChatRepository
import com.example.firebase.configureAppCheck
import com.example.localization.AppStrings
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.SettingsScreen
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
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        // STEP 2: Edge-to-edge dark styling
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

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
    val localSettings by preferencesStore.settings.collectAsStateWithLifecycle(
        initialValue = LocalAppSettings()
    )

    val isFirebaseConfigured = remember(context) {
        BuildConfig.HAS_GOOGLE_SERVICES && FirebaseApp.getApps(context).isNotEmpty()
    }

    var currentUser by remember {
        mutableStateOf<FirebaseUser?>(
            if (isFirebaseConfigured) Firebase.auth.currentUser else null
        )
    }
    DisposableEffect(isFirebaseConfigured) {
        if (!isFirebaseConfigured) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    OpenAvrestTheme(
        themeMode = localSettings.themeMode,
        isRtl = localSettings.appLanguage.isRtl,
    ) {
        val user = currentUser
        if (user == null || !isFirebaseConfigured) {
            AuthScreen(
                selectedLanguage = localSettings.appLanguage,
                onLanguageSelected = { lang ->
                    scope.launch { preferencesStore.setAppLanguage(lang) }
                },
                onAuthSuccess = {
                    if (isFirebaseConfigured) {
                        currentUser = Firebase.auth.currentUser
                    }
                },
                isFirebaseConfigured = isFirebaseConfigured,
            )
        } else {
            val uid = user.uid
            key(uid) {
                AuthenticatedAppContent(
                    currentUserId = uid,
                    userDisplayName = user.displayName.orEmpty(),
                    userEmail = user.email.orEmpty(),
                    preferencesStore = preferencesStore,
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedAppContent(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String,
    preferencesStore: UserPreferencesStore,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: ChatViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                ChatViewModel(
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail,
                    repository = ChatRepository(db = db, appContext = app),
                    geminiService = GeminiAssistantService(),
                    preferencesStore = preferencesStore,
                    voiceManager = VoiceManager(app),
                )
            }
        },
    )

    var showSettings by rememberSaveable(currentUserId) { mutableStateOf(false) }
    val settings by viewModel.localSettings.collectAsStateWithLifecycle()
    val strings = remember(settings.appLanguage) { AppStrings.forLanguage(settings.appLanguage) }

    if (showSettings) {
        SettingsScreen(
            settings = settings,
            userDisplayName = userDisplayName,
            userEmail = userEmail,
            strings = strings,
            onSelectLanguage = viewModel::updateAppLanguage,
            onSelectTheme = viewModel::updateThemeMode,
            onToggleSaveHistory = viewModel::updateSaveHistory,
            onToggleVoiceAutoRead = viewModel::updateVoiceAutoRead,
            onClearAllHistory = viewModel::clearAllHistory,
            onSignOut = {
                signOutUser(
                    credentialManager = credentialManager,
                    scope = scope,
                    onSignOutComplete = { showSettings = false },
                )
            },
            onBack = { showSettings = false },
        )
    } else {
        ChatScreen(
            viewModel = viewModel,
            onOpenSettings = { showSettings = true },
        )
    }
}
