package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ui.VoiceScreenState
import com.example.ui.components.FirebaseSampleNoticeBanner
import com.example.ui.components.SampleBadge
import com.example.voice.VoiceUiState

@Composable
fun VoiceScreen(
    voiceScreenState: VoiceScreenState,
    hardwareState: VoiceUiState,
    autoSpeakReplies: Boolean,
    isLiveGeminiEnabled: Boolean,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onClearError: () -> Unit,
    onSubmitQuickPrompt: (String) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onSpeakToggle: (text: String, id: String) -> Unit,
    onStopSpeaking: () -> Unit,
    onOpenInChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var quickPrompt by rememberSaveable { mutableStateOf("") }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            onStartListening()
        }
    }

    val statusText = when {
        hardwareState.isListening -> stringResource(R.string.voice_listening)
        voiceScreenState.isGenerating -> stringResource(R.string.voice_thinking)
        hardwareState.isSpeaking -> stringResource(R.string.voice_speaking)
        else -> stringResource(R.string.voice_tap_to_speak)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.voice_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.voice_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilterChip(
                    selected = autoSpeakReplies,
                    onClick = { onToggleAutoSpeak(!autoSpeakReplies) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text("Auto-speak") },
                    modifier = Modifier.testTag("voice_autospeak_chip"),
                )
            }

            if (!isLiveGeminiEnabled) {
                FirebaseSampleNoticeBanner(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                // Interactive animated voice orb
                AnimatedVoiceOrb(
                    isListening = hardwareState.isListening,
                    isSpeaking = hardwareState.isSpeaking,
                    isGenerating = voiceScreenState.isGenerating,
                    rmsDb = hardwareState.rmsDb,
                    onClick = {
                        when {
                            hardwareState.isListening -> onStopListening()
                            hardwareState.isSpeaking -> onStopSpeaking()
                            !hasMicPermission -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            else -> onStartListening()
                        }
                    },
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = statusText,
                    style = MaterialTheme.typography.titleLarge,
                    color = when {
                        hardwareState.isListening -> MaterialTheme.colorScheme.primary
                        hardwareState.isSpeaking -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )

                if (hardwareState.partialTranscript.isNotBlank() && hardwareState.isListening) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "\"${hardwareState.partialTranscript}\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                val activeVoiceError = voiceScreenState.errorMessage ?: hardwareState.errorMessage
                if (activeVoiceError != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onClearError() },
                    ) {
                        Text(
                            text = activeVoiceError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (!hasMicPermission) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.voice_permission_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                modifier = Modifier.testTag("voice_grant_mic_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.voice_grant_mic))
                            }
                        }
                    }
                } else if (!hardwareState.isSpeechAvailable) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.voice_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Transcript & Reply Cards
                if (voiceScreenState.lastSpokenPrompt.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = stringResource(R.string.voice_you_said),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = voiceScreenState.lastSpokenPrompt,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (voiceScreenState.assistantReply.isNotBlank() || voiceScreenState.isGenerating) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.voice_assistant_reply),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (!isLiveGeminiEnabled) {
                                    SampleBadge()
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = voiceScreenState.assistantReply.ifBlank { stringResource(R.string.voice_thinking) },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (voiceScreenState.assistantReply.isNotBlank() && !voiceScreenState.isGenerating) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    IconButton(
                                        onClick = { copyToClipboard(context, voiceScreenState.assistantReply) },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = stringResource(R.string.chat_copy_message_cd),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                    val speakingReply = hardwareState.isSpeaking && hardwareState.speakingId == "voice_reply"
                                    IconButton(
                                        onClick = { onSpeakToggle(voiceScreenState.assistantReply, "voice_reply") },
                                    ) {
                                        Icon(
                                            imageVector = if (speakingReply) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = stringResource(
                                                if (speakingReply) R.string.chat_stop_speaking_cd else R.string.chat_speak_message_cd,
                                            ),
                                            tint = if (speakingReply) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    if (voiceScreenState.lastConversationId != null) {
                                        OutlinedButton(
                                            onClick = onOpenInChat,
                                            modifier = Modifier.testTag("voice_open_chat_button"),
                                        ) {
                                            Text(stringResource(R.string.voice_open_chat))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Text fallback composer for voice testing & devices without mic
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                ) {
                    TextField(
                        value = quickPrompt,
                        onValueChange = { quickPrompt = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.voice_quick_prompt_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (quickPrompt.isNotBlank()) {
                                    onSubmitQuickPrompt(quickPrompt)
                                    quickPrompt = ""
                                }
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("voice_quick_prompt_field"),
                    )
                    IconButton(
                        onClick = {
                            if (quickPrompt.isNotBlank()) {
                                onSubmitQuickPrompt(quickPrompt)
                                quickPrompt = ""
                            }
                        },
                        enabled = quickPrompt.isNotBlank() && !voiceScreenState.isGenerating,
                        modifier = Modifier.testTag("voice_submit_prompt_button"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(
                                    if (quickPrompt.isNotBlank()) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.voice_submit_cd),
                                tint = if (quickPrompt.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedVoiceOrb(
    isListening: Boolean,
    isSpeaking: Boolean,
    isGenerating: Boolean,
    rmsDb: Float,
    onClick: () -> Unit,
) {
    val active = isListening || isSpeaking || isGenerating
    val transition = rememberInfiniteTransition(label = "voice_pulse")
    val wave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 1100 else 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave",
    )
    val rmsScale by animateFloatAsState(
        targetValue = if (isListening) (1f + (rmsDb / 28f).coerceIn(0f, 0.22f)) else 1f,
        animationSpec = spring(stiffness = 220f),
        label = "rmsScale",
    )
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary
    val ringColor = when {
        isListening -> primary
        isSpeaking -> tertiary
        else -> secondary
    }
    val orbCd = stringResource(R.string.voice_orb_cd)

    Box(
        modifier = Modifier
            .size(220.dp)
            .semantics { contentDescription = orbCd }
            .testTag("voice_orb_button")
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseRadius = size.minDimension * 0.34f
            if (active) {
                val r1 = baseRadius + (size.minDimension * 0.16f) * wave
                drawCircle(
                    color = ringColor.copy(alpha = (1f - wave) * 0.45f),
                    radius = r1,
                    style = Stroke(width = 3.dp.toPx()),
                )
                val w2 = (wave + 0.5f) % 1f
                val r2 = baseRadius + (size.minDimension * 0.16f) * w2
                drawCircle(
                    color = ringColor.copy(alpha = (1f - w2) * 0.3f),
                    radius = r2,
                    style = Stroke(width = 2.dp.toPx()),
                )
            } else {
                drawCircle(
                    color = ringColor.copy(alpha = 0.16f),
                    radius = baseRadius + 16.dp.toPx(),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }

        Box(
            modifier = Modifier
                .size(144.dp)
                .scale(rmsScale)
                .clip(CircleShape)
                .border(
                    width = if (active) 3.dp else 1.5.dp,
                    brush = Brush.linearGradient(listOf(primary, ringColor, secondary)),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_aayush_orb),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x33070B14)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x990B1120),
                ) {
                    Icon(
                        imageVector = if (isListening || isSpeaking) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .padding(14.dp)
                            .size(28.dp),
                    )
                }
            }
        }
    }
}
