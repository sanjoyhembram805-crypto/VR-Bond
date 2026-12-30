package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.BlueHeartRepository
import com.example.data.SecurityUtils
import com.example.data.SyncPrefsDataStore
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.findActivity
import com.example.ui.AuthManager
import com.example.ui.BlueHeartViewModel
import com.example.ui.components.BlueHeartBadge
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.screens.PairingScreen
import com.example.ui.screens.PinLockScreen
import com.example.ui.screens.PrivacyScreen
import com.example.ui.theme.BlueHeartTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class HomeTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    CHAT(R.string.nav_chat, Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_chat"),
    GALLERY(R.string.nav_gallery, Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary, "nav_gallery"),
    PRIVACY(R.string.nav_privacy, Icons.Filled.Shield, Icons.Outlined.Shield, "nav_privacy")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BlueHeartRoot()
        }
    }
}

@Composable
private fun BlueHeartRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        BlueHeartTheme {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: BlueHeartViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        BlueHeartViewModel(
                            repository = BlueHeartRepository(db),
                            syncPrefs = SyncPrefsDataStore(app),
                            currentUserId = uid,
                            initialDisplayName = user.displayName ?: user.email?.substringBefore("@") ?: "Member",
                            initialEmail = user.email.orEmpty()
                        )
                    }
                }
            )
            AuthenticatedApp(viewModel = viewModel)
        }
    }
}

@Composable
private fun AuthenticatedApp(viewModel: BlueHeartViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val darkTheme = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val spacesState by viewModel.mySpacesState.collectAsStateWithLifecycle()
    val activeSpaceState by viewModel.activeSpaceState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val galleryState by viewModel.galleryState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val isSyncRunning by viewModel.isSyncRunning.collectAsStateWithLifecycle()
    val syncFolderUri by viewModel.syncFolderUri.collectAsStateWithLifecycle()
    val pendingMedia by viewModel.pendingMedia.collectAsStateWithLifecycle()
    val pinUnlocked by viewModel.pinUnlocked.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val activeSpace = (activeSpaceState as? UiState.Success)?.data

    // Apply Android FLAG_SECURE screenshot protection dynamically when enabled
    val screenshotGuard = profile?.screenshotProtection ?: true
    DisposableEffect(screenshotGuard) {
        val window = context.findActivity()?.window
        if (screenshotGuard) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose { }
    }

    var currentTab by remember { mutableStateOf(HomeTab.CHAT) }
    var settingUpPin by remember { mutableStateOf(false) }
    var firstPinDraft by remember { mutableStateOf<String?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeBannerMessage()
        }
    }

    val performSignOut: () -> Unit = {
        AuthManager.signOut(credentialManager, scope)
    }

    BlueHeartTheme(darkTheme = darkTheme) {
        when {
            // 1. PIN Setup flow
            settingUpPin -> {
                BackHandler {
                    settingUpPin = false
                    firstPinDraft = null
                    pinError = null
                }
                PinLockScreen(
                    title = if (firstPinDraft == null) "Set a 4-digit PIN" else "Confirm your PIN",
                    subtitle = if (firstPinDraft == null) "Stored only as a salted SHA-256 hash."
                    else "Re-enter the same 4 digits to confirm.",
                    errorText = pinError,
                    canCancel = true,
                    onCancel = {
                        settingUpPin = false
                        firstPinDraft = null
                        pinError = null
                    },
                    onPinComplete = { entered ->
                        val first = firstPinDraft
                        if (first == null) {
                            firstPinDraft = entered
                            pinError = null
                        } else if (entered == first) {
                            val hash = SecurityUtils.hashPin(entered)
                            viewModel.enablePinLock(hash)
                            settingUpPin = false
                            firstPinDraft = null
                            pinError = null
                        } else {
                            firstPinDraft = null
                            pinError = "PINs did not match. Try again."
                        }
                    }
                )
            }

            // 2. PIN Lock gate when enabled
            profile != null && profile.appLockEnabled && profile.pinHash.isNotBlank() && !pinUnlocked -> {
                PinLockScreen(
                    title = "BlueHeart is locked",
                    subtitle = "Enter your 4-digit privacy PIN.",
                    errorText = pinError,
                    onSignOutFallback = performSignOut,
                    onPinComplete = { entered ->
                        if (SecurityUtils.verifyPin(entered, profile.pinHash)) {
                            pinError = null
                            viewModel.unlockWithPin()
                        } else {
                            pinError = "Incorrect PIN. Please try again."
                        }
                    }
                )
            }

            // 3. Initial loading state
            profileState is UiState.Loading || spacesState is UiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            // 4. Pairing screen when user has not created/joined a private space yet
            activeSpace == null -> {
                PairingScreen(
                    userName = profile?.displayName ?: "Friend",
                    isBusy = isBusy,
                    onCreateSpace = viewModel::createSpace,
                    onJoinSpace = viewModel::joinSpace,
                    onSignOut = performSignOut
                )
            }

            // 5. Main authenticated experience (Chat, Shared Gallery, Privacy & Access)
            else -> {
                if (currentTab != HomeTab.CHAT) {
                    BackHandler { currentTab = HomeTab.CHAT }
                }

                val messages = (messagesState as? UiState.Success)?.data.orEmpty()
                val galleryItems = (galleryState as? UiState.Success)?.data.orEmpty()
                val safeProfile = profile ?: UserProfile(
                    id = viewModel.currentUserId,
                    userId = viewModel.currentUserId,
                    displayName = "Member"
                )

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!useRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 3.dp
                                ) {
                                    HomeTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = stringResource(tab.labelRes)
                                                )
                                            },
                                            label = { Text(stringResource(tab.labelRes)) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useRail) {
                                NavigationRail(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                ) {
                                    Spacer(Modifier.height(14.dp))
                                    BlueHeartBadge(sizeDp = 38)
                                    Spacer(Modifier.height(20.dp))
                                    HomeTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { currentTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = stringResource(tab.labelRes)
                                                )
                                            },
                                            label = { Text(stringResource(tab.labelRes)) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                when (currentTab) {
                                    HomeTab.CHAT -> ChatScreen(
                                        space = activeSpace,
                                        currentUserId = viewModel.currentUserId,
                                        messages = messages,
                                        hidePreviews = safeProfile.hidePreviews,
                                        isBusy = isBusy,
                                        pendingMedia = pendingMedia,
                                        onSendText = viewModel::sendTextMessage,
                                        onPickMediaUri = { uri -> viewModel.prepareChatMedia(context, uri) },
                                        onConfirmSendMedia = viewModel::sendPendingMedia,
                                        onCancelPendingMedia = viewModel::clearPendingMedia,
                                        onSaveToGallery = viewModel::saveChatMediaToGallery,
                                        onDeleteMessage = viewModel::deleteMessage,
                                        onMessagesVisible = viewModel::markVisibleMessagesRead,
                                        onCopiedNotice = viewModel::showMessage,
                                        onOpenPrivacyTab = { currentTab = HomeTab.PRIVACY }
                                    )

                                    HomeTab.GALLERY -> GalleryScreen(
                                        space = activeSpace,
                                        currentUserId = viewModel.currentUserId,
                                        items = galleryItems,
                                        hidePreviews = safeProfile.hidePreviews,
                                        isBusy = isBusy,
                                        onAddMediaUris = { uris -> viewModel.uploadDirectToGallery(context, uris) },
                                        onToggleFavorite = viewModel::toggleGalleryFavorite,
                                        onDeleteItem = viewModel::deleteGalleryItem,
                                        onOpenPrivacyTab = { currentTab = HomeTab.PRIVACY }
                                    )

                                    HomeTab.PRIVACY -> PrivacyScreen(
                                        profile = safeProfile,
                                        space = activeSpace,
                                        currentUserId = viewModel.currentUserId,
                                        syncFolderUri = syncFolderUri,
                                        isSyncRunning = isSyncRunning,
                                        themeMode = themeMode,
                                        onTogglePhotoAccess = viewModel::setPhotoAccessApproved,
                                        onToggleAutoSync = viewModel::setAutoSyncEnabled,
                                        onSelectAutoDeleteDays = viewModel::setAutoDeleteDays,
                                        onSaveSyncFolder = viewModel::saveSyncFolder,
                                        onClearSyncFolder = viewModel::clearSyncFolder,
                                        onRunSyncNow = { viewModel.runFolderAutoSync(context) },
                                        onRequestSetupPin = {
                                            firstPinDraft = null
                                            pinError = null
                                            settingUpPin = true
                                        },
                                        onDisablePin = viewModel::disablePinLock,
                                        onLockNow = viewModel::relock,
                                        onToggleScreenshotProtection = viewModel::updateScreenshotProtection,
                                        onToggleHidePreviews = viewModel::updateHidePreviews,
                                        onToggleReadReceipts = viewModel::updateReadReceipts,
                                        onChangeThemeMode = viewModel::setThemeMode,
                                        onCopiedNotice = viewModel::showMessage,
                                        onSignOut = performSignOut
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
