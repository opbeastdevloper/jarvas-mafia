package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.CoreVisualState
import com.example.core.PreferredLanguage
import com.example.core.UserProfile
import com.example.engines.VoiceStatus
import com.example.ui.components.HolographicCore

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CoreVoiceScreen(
    profile: UserProfile,
    coreState: CoreVisualState,
    voiceStatus: VoiceStatus,
    isThinking: Boolean,
    streamingReply: String,
    lastReply: String,
    volumePercent: Int,
    emergencyStopped: Boolean,
    onMicTap: () -> Unit,
    onStopVoice: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onPickScreenshot: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onGeneratePlan: (String) -> Unit,
    onOpenSettingsTarget: (String) -> Unit,
    onDraftEmail: () -> Unit,
    onResumeFromStop: () -> Unit,
    onNavigateToChat: () -> Unit
) {
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf("") }
    var showPlanDialog by remember { mutableStateOf(false) }
    var planGoalInput by remember { mutableStateOf("") }
    var sliderVol by remember(volumePercent) { mutableFloatStateOf(volumePercent.toFloat()) }

    val activeLang = PreferredLanguage.fromRaw(profile.preferredLanguage)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Language & Wake Word Status strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "LANG: ${activeLang.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                AssistChip(
                    onClick = { onToggleWakeWord(!profile.wakeWordEnabled) },
                    label = {
                        Text(
                            text = if (profile.wakeWordEnabled) "Wake Word ON" else "Hey Jarvis OFF",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (profile.wakeWordEnabled) Icons.Rounded.Hearing else Icons.Rounded.MicOff,
                            contentDescription = "Toggle Hey Jarvis wake word",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("wake_word_chip")
                )
            }

            // Animated Blue Holographic Core
            HolographicCore(
                state = coreState,
                amplitude = voiceStatus.amplitude,
                coreSize = 236.dp,
                onClick = {
                    if (emergencyStopped) onResumeFromStop() else onMicTap()
                }
            )

            // Live partial transcript or guidance
            val caption = when {
                emergencyStopped -> "Core halted by Emergency Stop. Tap Resume or the core to re-engage."
                voiceStatus.partialTranscript.isNotBlank() -> "\"${voiceStatus.partialTranscript}\""
                voiceStatus.isListening && !voiceStatus.isWakeWordListening -> "Listening now... speak in English, Hindi, or Urdu."
                voiceStatus.isWakeWordListening -> "Standing by while app is open — say \"Hey Jarvis\"."
                voiceStatus.isSpeaking -> "Speaking response. Tap Stop to interrupt anytime."
                isThinking -> "Processing with Gemini AI..."
                else -> "Tap the holographic core or microphone to issue a voice command."
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            // Primary voice action row
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (emergencyStopped) {
                    Button(
                        onClick = onResumeFromStop,
                        modifier = Modifier.testTag("resume_core_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Resume Core")
                    }
                } else {
                    Button(
                        onClick = onMicTap,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("voice_command_button")
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(if (voiceStatus.isListening) "Listening..." else "Speak Command")
                    }
                }

                if (voiceStatus.isSpeaking || voiceStatus.isListening || isThinking) {
                    OutlinedButton(
                        onClick = onStopVoice,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("interrupt_voice_button")
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Interrupt")
                    }
                }
            }

            // Live streaming or last reply card
            val displayReply = streamingReply.ifBlank { lastReply }
            AnimatedVisibility(visible = displayReply.isNotBlank()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (streamingReply.isNotBlank()) "LIVE RESPONSE" else "LATEST RESPONSE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(onClick = onNavigateToChat) {
                                Text("Open Chat")
                            }
                        }
                        Text(
                            text = displayReply,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Device Volume Control card (real AudioManager)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.VolumeUp,
                                contentDescription = "Device media volume",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text("System Media Volume", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "${sliderVol.toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = sliderVol,
                        onValueChange = { sliderVol = it },
                        onValueChangeFinished = { onVolumeChange(sliderVol.toInt()) },
                        valueRange = 0f..100f,
                        modifier = Modifier.testTag("volume_slider")
                    )
                }
            }

            // Quick AI & Automation actions
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Quick Engines",
                        style = MaterialTheme.typography.titleMedium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                onPickScreenshot()
                                onNavigateToChat()
                            },
                            label = { Text("Analyze Screenshot") },
                            leadingIcon = { Icon(Icons.Rounded.ImageSearch, null, Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("quick_screenshot_chip")
                        )
                        AssistChip(
                            onClick = { showUrlDialog = true },
                            label = { Text("Summarize Site") },
                            leadingIcon = { Icon(Icons.Rounded.Language, null, Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("quick_summarize_site_chip")
                        )
                        AssistChip(
                            onClick = { showPlanDialog = true },
                            label = { Text("Plan Multi-Step") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp)) },
                            modifier = Modifier.testTag("quick_plan_chip")
                        )
                        AssistChip(
                            onClick = { onOpenSettingsTarget("wifi") },
                            label = { Text("Wi-Fi Settings") },
                            leadingIcon = { Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp)) }
                        )
                        AssistChip(
                            onClick = onDraftEmail,
                            label = { Text("Draft Email") },
                            leadingIcon = { Icon(Icons.Rounded.Email, null, Modifier.size(18.dp)) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Summarize Website") },
            text = {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Website URL (e.g. wikipedia.org/...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = urlInput.trim()
                        if (cleaned.isNotEmpty()) {
                            onSubmitCommand("Summarize $cleaned")
                            onNavigateToChat()
                        }
                        urlInput = ""
                        showUrlDialog = false
                    }
                ) {
                    Text("Summarize")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showPlanDialog) {
        AlertDialog(
            onDismissRequest = { showPlanDialog = false },
            title = { Text("Multi-Step Task Planner") },
            text = {
                OutlinedTextField(
                    value = planGoalInput,
                    onValueChange = { planGoalInput = it },
                    label = { Text("Describe the goal to plan") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val goal = planGoalInput.trim()
                        if (goal.isNotEmpty()) onGeneratePlan(goal)
                        planGoalInput = ""
                        showPlanDialog = false
                    }
                ) {
                    Text("Generate Plan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPlanDialog = false }) { Text("Cancel") }
            }
        )
    }
}
