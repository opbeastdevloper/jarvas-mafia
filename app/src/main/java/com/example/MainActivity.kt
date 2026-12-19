package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.core.MultiStepPlan
import com.example.core.ThemeMode
import com.example.core.UiState
import com.example.core.UserProfile
import com.example.core.configureAppCheck
import com.example.engines.MemoryRepository
import com.example.ui.JarvisViewModel
import com.example.ui.components.PermissionConfirmDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CoreVoiceScreen
import com.example.ui.screens.HistoryTasksScreen
import com.example.ui.screens.MemorySecurityScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.JarvisTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class JarvisDestination(val label: String, val icon: ImageVector, val testTag: String) {
    CORE("Core", Icons.Rounded.GraphicEq, "nav_core"),
    CHAT("Chat", Icons.Rounded.Chat, "nav_chat"),
    HISTORY("Tasks", Icons.Rounded.History, "nav_history"),
    MEMORY("Safety", Icons.Rounded.Security, "nav_memory"),
    SETTINGS("Settings", Icons.Rounded.Settings, "nav_settings")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check MUST run before setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            JarvisRootApp()
        }
    }
}

@Composable
private fun JarvisRootApp() {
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
        JarvisTheme(themeMode = ThemeMode.DARK) {
            AuthScreen(
                onAuthSuccess = { currentUser = Firebase.auth.currentUser }
            )
        }
    } else {
        key(user.uid) {
            AuthenticatedJarvisShell(
                currentUserId = user.uid,
                userEmail = user.email,
                displayName = user.displayName ?: "Commander"
            )
        }
    }
}

@Composable
private fun AuthenticatedJarvisShell(
    currentUserId: String,
    userEmail: String?,
    displayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: JarvisViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                JarvisViewModel(
                    appContext = app,
                    currentUserId = currentUserId,
                    displayName = displayName,
                    memoryRepository = MemoryRepository(db)
                )
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val documentsState by viewModel.documentsState.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val isThinking by viewModel.isThinking.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val lastReply by viewModel.lastAssistantReply.collectAsStateWithLifecycle()
    val volumePercent by viewModel.volumePercent.collectAsStateWithLifecycle()
    val pendingAction by viewModel.pendingAction.collectAsStateWithLifecycle()
    val banner by viewModel.banner.collectAsStateWithLifecycle()
    val emergencyStopped by viewModel.emergencyStopped.collectAsStateWithLifecycle()
    val attachedBitmap by viewModel.attachedBitmap.collectAsStateWithLifecycle()
    val attachedLabel by viewModel.attachedLabel.collectAsStateWithLifecycle()
    val activePlan by viewModel.activePlan.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data ?: UserProfile(
        userId = currentUserId,
        displayName = displayName
    )
    val themeMode = ThemeMode.fromRaw(profile.themeMode)
    val coreState = viewModel.currentCoreVisualState()

    var currentDestination by remember { mutableStateOf(JarvisDestination.CORE) }
    if (currentDestination != JarvisDestination.CORE) {
        BackHandler { currentDestination = JarvisDestination.CORE }
    }

    var pendingWakeWordAfterPerm by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            if (pendingWakeWordAfterPerm) {
                pendingWakeWordAfterPerm = false
                viewModel.toggleWakeWord(true)
            } else {
                viewModel.startVoiceCommand()
            }
        } else {
            pendingWakeWordAfterPerm = false
            viewModel.showBanner("Microphone permission denied. Voice input requires mic access.", isError = true)
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachScreenshotUri(uri)
        }
    }

    val requestMicForCommand = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.startVoiceCommand()
        } else {
            pendingWakeWordAfterPerm = false
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val requestWakeWordToggle: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.toggleWakeWord(false)
        } else {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.toggleWakeWord(true)
            } else {
                pendingWakeWordAfterPerm = true
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val pickScreenshot: () -> Unit = {
        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    JarvisTheme(themeMode = themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.windowInsetsPadding(WindowInsets(0))) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "JARVIS AI",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = currentDestination.label.uppercase() + " • " + coreState.statusLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = viewModel::emergencyStop,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier.testTag("emergency_stop_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.StopCircle,
                                        contentDescription = "Emergency Stop",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("STOP", style = MaterialTheme.typography.labelLarge)
                                }
                            }

                            AnimatedVisibility(visible = banner != null || voiceStatus.lastError != null) {
                                val text = banner?.message ?: voiceStatus.lastError.orEmpty()
                                val isErr = banner?.isError ?: (voiceStatus.lastError != null)
                                Surface(
                                    color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isErr) {
                                            Icon(
                                                Icons.Rounded.Warning,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(onClick = viewModel::dismissBanner) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss banner")
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar {
                            JarvisDestination.entries.forEach { dest ->
                                NavigationBarItem(
                                    selected = currentDestination == dest,
                                    onClick = { currentDestination = dest },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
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
                    if (useNavRail) {
                        NavigationRail {
                            JarvisDestination.entries.forEach { dest ->
                                NavigationRailItem(
                                    selected = currentDestination == dest,
                                    onClick = { currentDestination = dest },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        when (currentDestination) {
                            JarvisDestination.CORE -> CoreVoiceScreen(
                                profile = profile,
                                coreState = coreState,
                                voiceStatus = voiceStatus,
                                isThinking = isThinking,
                                streamingReply = streamingReply,
                                lastReply = lastReply,
                                volumePercent = volumePercent,
                                emergencyStopped = emergencyStopped,
                                onMicTap = requestMicForCommand,
                                onStopVoice = viewModel::stopVoiceOrSpeech,
                                onToggleWakeWord = requestWakeWordToggle,
                                onVolumeChange = viewModel::setVolume,
                                onPickScreenshot = pickScreenshot,
                                onSubmitCommand = viewModel::submitPrompt,
                                onGeneratePlan = viewModel::generateTaskPlan,
                                onOpenSettingsTarget = viewModel::openSystemSetting,
                                onDraftEmail = viewModel::launchEmailDraft,
                                onResumeFromStop = viewModel::resetFromEmergencyStop,
                                onNavigateToChat = { currentDestination = JarvisDestination.CHAT }
                            )

                            JarvisDestination.CHAT -> ChatScreen(
                                messagesState = messagesState,
                                isThinking = isThinking,
                                streamingReply = streamingReply,
                                attachedBitmap = attachedBitmap,
                                attachedLabel = attachedLabel,
                                onSendPrompt = viewModel::submitPrompt,
                                onMicTap = requestMicForCommand,
                                onPickScreenshot = pickScreenshot,
                                onClearAttachment = viewModel::clearAttachment,
                                onRequestClearChat = viewModel::requestClearChat
                            )

                            JarvisDestination.HISTORY -> HistoryTasksScreen(
                                tasksState = tasksState,
                                documentsState = documentsState,
                                onSaveDocument = viewModel::saveDocument,
                                onDeleteDocument = viewModel::requestDeleteDocument
                            )

                            JarvisDestination.MEMORY -> MemorySecurityScreen(
                                profile = profile,
                                memoriesState = memoriesState,
                                onAddMemory = viewModel::addMemory,
                                onToggleMemory = viewModel::toggleMemoryApproval,
                                onDeleteMemory = viewModel::requestDeleteMemory,
                                onToggleRequireConfirm = {
                                    viewModel.updatePreference(mapOf("requireConfirmCommands" to it))
                                }
                            )

                            JarvisDestination.SETTINGS -> SettingsScreen(
                                userEmail = userEmail,
                                profile = profile,
                                onUpdatePreference = viewModel::updatePreference,
                                onToggleWakeWord = requestWakeWordToggle,
                                onOpenSystemSetting = viewModel::openSystemSetting,
                                onSignOut = {
                                    signOutUser(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onBeforeSignOut = viewModel::prepareSignOut
                                    )
                                }
                            )
                        }
                    }
                }
            }

            pendingAction?.let { request ->
                PermissionConfirmDialog(
                    request = request,
                    onApprove = viewModel::approvePendingAction,
                    onDeny = viewModel::denyPendingAction
                )
            }

            activePlan?.let { plan ->
                MultiStepPlanDialog(
                    plan = plan,
                    onSaveAsDoc = { viewModel.savePlanAsDocument(plan) },
                    onDismiss = viewModel::dismissPlan
                )
            }
        }
    }
}

@Composable
private fun MultiStepPlanDialog(
    plan: MultiStepPlan,
    onSaveAsDoc: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(plan.goal) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(plan.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                plan.steps.forEach { step ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "${step.index}. [${step.engine}] ${step.title}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            if (step.commandHint.isNotBlank()) {
                                Text(
                                    text = step.commandHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (step.requiresConfirmation) {
                                Text(
                                    text = "Approval required before execution",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onSaveAsDoc) {
                Text("Save to Documents")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
