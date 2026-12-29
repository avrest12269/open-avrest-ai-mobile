package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.ChatLanguageMode
import com.example.data.model.ChatMessage
import com.example.localization.LocalizedStrings
import com.example.ui.theme.LocalAvrestColors
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.ui.theme.VazirmatnFamily
import com.example.ui.theme.containsRtlScript
import com.example.ui.viewmodel.PendingAttachment
import com.example.voice.VoiceListenState
import java.io.File

@Composable
fun AvrestEmblemLogo(
    size: Dp = 36.dp,
    animatedGlow: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAvrestColors.current
    val scale = if (animatedGlow) {
        val transition = rememberInfiniteTransition(label = "emblemGlow")
        val value by transition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "emblemScale",
        )
        value
    } else 1f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        if (animatedGlow) {
            Box(
                modifier = Modifier
                    .size(size)
                    .scale(scale * 1.2f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                palette.neonPurple.copy(alpha = 0.4f),
                                palette.electricBlue.copy(alpha = 0.15f),
                                Color.Transparent,
                            )
                        )
                    )
            )
        }
        AsyncImage(
            model = R.drawable.ic_avrest_emblem_1797442229923,
            contentDescription = "Open Avrest AI",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.28f))
                .border(1.dp, palette.accentGradient, RoundedCornerShape(size * 0.28f)),
        )
    }
}

@Composable
fun UserChatBubble(
    message: ChatMessage,
    strings: LocalizedStrings,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAvrestColors.current
    val isRtl = containsRtlScript(message.text)
    val font = if (isRtl) VazirmatnFamily else PlusJakartaSansFamily

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp))
                .background(palette.userBubbleGradient)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp),
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (message.hasImage) {
                    val thumbFile = message.localImagePath?.let { File(it) }
                    if (thumbFile != null && thumbFile.exists()) {
                        AsyncImage(
                            model = thumbFile,
                            contentDescription = strings.imageAnalyzedBadge,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Black.copy(alpha = 0.25f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Image,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = strings.imageAnalyzedBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = font,
                            textDirection = if (isRtl) TextDirection.Rtl else TextDirection.Ltr,
                        ),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
fun AssistantChatBubble(
    message: ChatMessage,
    isLastAssistantMessage: Boolean,
    isSpeaking: Boolean,
    strings: LocalizedStrings,
    onToggleSpeak: () -> Unit,
    onRegenerate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAvrestColors.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp),
            color = palette.aiBubbleBackground,
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AvrestEmblemLogo(size = 24.dp)
                    Text(
                        text = strings.appName,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                MarkdownMessageText(
                    markdown = message.text,
                    textColor = palette.textPrimary,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(message.text))
                            copied = true
                        },
                        modifier = Modifier.testTag("copy_message_button"),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = strings.copyText,
                            tint = if (copied) palette.successColor else palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    IconButton(
                        onClick = onToggleSpeak,
                        modifier = Modifier.testTag("speak_message_button"),
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isSpeaking) strings.stopReading else strings.readAloud,
                            tint = if (isSpeaking) palette.cyanGlow else palette.textMuted,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    if (isLastAssistantMessage) {
                        IconButton(
                            onClick = onRegenerate,
                            modifier = Modifier.testTag("regenerate_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = strings.regenerate,
                                tint = palette.textMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StreamingAssistantBubble(
    streamingText: String,
    strings: LocalizedStrings,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAvrestColors.current
    val infiniteTransition = rememberInfiniteTransition(label = "streaming")
    val dotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotAlpha",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp),
            color = palette.aiBubbleBackground,
            border = BorderStroke(1.dp, palette.accentGradient),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AvrestEmblemLogo(size = 24.dp, animatedGlow = true)
                    Text(
                        text = strings.appName,
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.cyanGlow,
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(palette.neonPurple.copy(alpha = dotAlpha))
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (streamingText.isBlank()) {
                    Text(
                        text = strings.thinking,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary.copy(alpha = dotAlpha),
                    )
                } else {
                    MarkdownMessageText(
                        markdown = "$streamingText ▍",
                        textColor = palette.textPrimary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
fun ModernMessageInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    pendingAttachment: PendingAttachment?,
    onRemoveAttachment: () -> Unit,
    onPickImage: () -> Unit,
    voiceListenState: VoiceListenState,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    chatLanguageMode: ChatLanguageMode,
    onChangeChatLanguageMode: (ChatLanguageMode) -> Unit,
    isGenerating: Boolean,
    onSend: () -> Unit,
    onStopGenerating: () -> Unit,
    strings: LocalizedStrings,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAvrestColors.current
    var showLanguageMenu by remember { mutableStateOf(false) }
    val isRtlText = containsRtlScript(text)
    val canSend = (text.isNotBlank() || pendingAttachment != null) && !isGenerating

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        palette.background.copy(alpha = 0.92f),
                        palette.background,
                    )
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        // Voice Listening Banner
        AnimatedVisibility(
            visible = voiceListenState is VoiceListenState.Listening,
            enter = fadeIn() + scaleIn(initialScale = 0.95f),
            exit = fadeOut() + scaleOut(targetScale = 0.95f),
        ) {
            val listening = voiceListenState as? VoiceListenState.Listening
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.accentGradient),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = palette.cyanGlow,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = strings.listeningPrompt,
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.cyanGlow,
                            )
                            if (listening != null && listening.partialText.isNotBlank()) {
                                Text(
                                    text = listening.partialText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    text = strings.tapToStopVoice,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted,
                                )
                            }
                        }
                    }
                    Row {
                        IconButton(onClick = onCancelVoice) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = strings.cancel,
                                tint = palette.textSecondary,
                            )
                        }
                        IconButton(onClick = onStopVoice) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = strings.confirm,
                                tint = palette.successColor,
                            )
                        }
                    }
                }
            }
        }

        // Attached Image Preview Chip
        AnimatedVisibility(visible = pendingAttachment != null) {
            pendingAttachment?.let { attachment ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.borderAccent.copy(alpha = 0.5f)),
                    modifier = Modifier.padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            bitmap = attachment.bitmap.asImageBitmap(),
                            contentDescription = strings.imageAttached,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = strings.imageAttached,
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textPrimary,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(onClick = onRemoveAttachment) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove image",
                                tint = palette.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Main floating capsule
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = palette.surfaceElevated,
            border = BorderStroke(
                width = 1.dp,
                brush = if (text.isNotBlank() || pendingAttachment != null) {
                    palette.accentGradient
                } else {
                    SolidColor(palette.borderSubtle)
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    if (text.isEmpty()) {
                        Text(
                            text = strings.askAnythingHint,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textMuted,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = palette.textPrimary,
                            fontFamily = if (isRtlText) VazirmatnFamily else PlusJakartaSansFamily,
                            textDirection = if (isRtlText) TextDirection.Rtl else TextDirection.Ltr,
                        ),
                        cursorBrush = SolidColor(palette.cyanGlow),
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_input_field"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPickImage,
                            modifier = Modifier.testTag("attach_image_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = strings.attachImage,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        IconButton(
                            onClick = {
                                if (voiceListenState is VoiceListenState.Listening) onStopVoice()
                                else onStartVoice()
                            },
                            modifier = Modifier.testTag("voice_input_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = strings.voiceInput,
                                tint = if (voiceListenState is VoiceListenState.Listening) {
                                    palette.cyanGlow
                                } else {
                                    palette.textSecondary
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        Box {
                            val modeLabel = if (chatLanguageMode == ChatLanguageMode.AUTO) {
                                strings.autoDetect
                            } else {
                                chatLanguageMode.chipLabel
                            }
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.borderSubtle),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(50))
                                    .clickable { showLanguageMenu = true }
                                    .testTag("chat_language_chip"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Language,
                                        contentDescription = strings.responseModeLabel,
                                        tint = palette.neonPurple,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = modeLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showLanguageMenu,
                                onDismissRequest = { showLanguageMenu = false },
                                containerColor = palette.surfaceElevated,
                            ) {
                                ChatLanguageMode.entries.forEach { mode ->
                                    val isSelected = mode == chatLanguageMode
                                    val label = if (mode == ChatLanguageMode.AUTO) {
                                        "${strings.autoDetect} (سۆرانی / کوردی بادینی / AR / EN)"
                                    } else {
                                        mode.menuLabel
                                    }
                                    DropdownMenuItem(
                                        trailingIcon = if (isSelected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = palette.cyanGlow,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        } else null,
                                        text = {
                                            Text(
                                                text = label,
                                                color = if (isSelected) palette.cyanGlow else palette.textPrimary,
                                            )
                                        },
                                        onClick = {
                                            onChangeChatLanguageMode(mode)
                                            showLanguageMenu = false
                                        },
                                        modifier = Modifier.testTag("chat_language_option_${mode.code}"),
                                    )
                                }
                            }
                        }
                    }

                    if (isGenerating) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(palette.errorColor.copy(alpha = 0.2f))
                                .border(1.dp, palette.errorColor, CircleShape)
                                .clickable(onClick = onStopGenerating)
                                .testTag("stop_generation_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = strings.stopReading,
                                tint = palette.errorColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (canSend) palette.accentGradient
                                    else SolidColor(palette.surface)
                                )
                                .clickable(enabled = canSend, onClick = onSend)
                                .testTag("send_message_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = strings.send,
                                tint = if (canSend) Color.White else palette.textMuted,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
