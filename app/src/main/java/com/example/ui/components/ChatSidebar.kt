package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ChatLanguageMode
import com.example.data.model.Conversation
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.data.model.UiState
import com.example.localization.LocalizedStrings
import com.example.ui.theme.LocalAvrestColors

@Composable
fun ChatSidebarContent(
    conversationsState: UiState<List<Conversation>>,
    activeConversationId: String?,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (String, String) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPremium: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    planTier: PlanTier = PlanTier.FREE,
    userDisplayName: String,
    userEmail: String,
    isGuestSession: Boolean = false,
    isSigningIn: Boolean = false,
    onGoogleSignIn: () -> Unit = {},
    strings: LocalizedStrings,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAvrestColors.current
    var renameTarget by remember { mutableStateOf<Conversation?>(null) }
    var renameDraft by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(palette.sidebarBackground)
            .safeDrawingPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // Brand Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            AvrestEmblemLogo(size = 34.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.appName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = strings.chatHistory,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.cyanGlow,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // New Chat CTA
        Button(
            onClick = onNewChat,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.accentGradient)
                .testTag("sidebar_new_chat_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = strings.newChat,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Search Bar
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = strings.searchChats,
                    tint = palette.textMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = strings.searchChats,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                        cursorBrush = SolidColor(palette.cyanGlow),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = strings.cancel,
                        tint = palette.textMuted,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable { onSearchQueryChange("") },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Conversation List
        Box(modifier = Modifier.weight(1f)) {
            when (conversationsState) {
                is UiState.Loading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = palette.neonPurple,
                            strokeWidth = 2.5.dp,
                        )
                    }
                }

                is UiState.Error -> {
                    Text(
                        text = conversationsState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.errorColor,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                is UiState.Success -> {
                    val filtered = remember(conversationsState.data, searchQuery) {
                        val q = searchQuery.trim()
                        if (q.isEmpty()) conversationsState.data
                        else conversationsState.data.filter {
                            it.title.contains(q, ignoreCase = true) ||
                                it.lastMessagePreview.contains(q, ignoreCase = true)
                        }
                    }

                    if (filtered.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChatBubbleOutline,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = strings.noHistoryYet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textMuted,
                            )
                        }
                    } else {
                        val pinned = filtered.filter { it.pinned }
                        val recent = filtered.filterNot { it.pinned }

                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                        ) {
                            if (pinned.isNotEmpty()) {
                                item(key = "header_pinned") {
                                    Text(
                                        text = strings.pinnedChats,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.neonPurple,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                                items(pinned, key = { it.id }) { conv ->
                                    SidebarConversationItem(
                                        conversation = conv,
                                        isSelected = conv.id == activeConversationId,
                                        strings = strings,
                                        onClick = { onSelectConversation(conv.id) },
                                        onRename = {
                                            renameTarget = conv
                                            renameDraft = conv.title
                                        },
                                        onTogglePin = { onTogglePin(conv.id, conv.pinned) },
                                        onDelete = { onDeleteConversation(conv.id) },
                                    )
                                }
                            }

                            if (recent.isNotEmpty()) {
                                item(key = "header_recent") {
                                    Text(
                                        text = strings.recentChats,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.textMuted,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                                items(recent, key = { it.id }) { conv ->
                                    SidebarConversationItem(
                                        conversation = conv,
                                        isSelected = conv.id == activeConversationId,
                                        strings = strings,
                                        onClick = { onSelectConversation(conv.id) },
                                        onRename = {
                                            renameTarget = conv
                                            renameDraft = conv.title
                                        },
                                        onTogglePin = { onTogglePin(conv.id, conv.pinned) },
                                        onDelete = { onDeleteConversation(conv.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = palette.borderSubtle, thickness = 1.dp)
        Spacer(modifier = Modifier.height(10.dp))

        // Quick shortcuts: Plan / Upgrade + Smart AI Memory
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (planTier == PlanTier.PREMIUM) palette.cyanGlow.copy(alpha = 0.14f) else palette.neonPurple.copy(alpha = 0.16f),
                border = BorderStroke(
                    1.dp,
                    if (planTier == PlanTier.PREMIUM) palette.cyanGlow.copy(alpha = 0.5f) else palette.neonPurple.copy(alpha = 0.5f),
                ),
                modifier = Modifier
                    .weight(1.2f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenPremium)
                    .testTag("sidebar_premium_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = null,
                        tint = if (planTier == PlanTier.PREMIUM) palette.cyanGlow else palette.neonPurple,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (planTier == PlanTier.PREMIUM) strings.planPremiumLabel
                        else "${strings.planPremiumLabel} ${PlanLimits.PREMIUM_MONTHLY_PRICE_USD}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.borderSubtle),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenMemory)
                    .testTag("sidebar_memory_button"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = palette.cyanGlow,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = strings.memoryTitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (isGuestSession) {
            Button(
                onClick = onGoogleSignIn,
                enabled = !isSigningIn,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = Color.White,
                    disabledContainerColor = palette.surfaceElevated,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accentGradient)
                    .testTag("sidebar_google_sign_in_button"),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        // User Profile + Settings Footer
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = onOpenSettings)
                .testTag("sidebar_settings_button"),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.accentGradient),
                ) {
                    if (isGuestSession) {
                        Icon(
                            imageVector = Icons.Rounded.PersonOutline,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    } else {
                        Text(
                            text = userDisplayName.firstOrNull()?.uppercase() ?: "A",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isGuestSession) strings.guestModeLabel
                        else userDisplayName.ifBlank { "Open Avrest User" },
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = if (isGuestSession) strings.guestModeLocalDesc else userEmail
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = strings.settings,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = palette.surfaceElevated,
            title = {
                Text(
                    text = strings.renameChat,
                    color = palette.textPrimary,
                )
            },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it.take(120) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (renameDraft.isNotBlank()) {
                            onRenameConversation(target.id, renameDraft.trim())
                        }
                        renameTarget = null
                    }
                ) {
                    Text(strings.confirm, color = palette.cyanGlow)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text(strings.cancel, color = palette.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun SidebarConversationItem(
    conversation: Conversation,
    isSelected: Boolean,
    strings: LocalizedStrings,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalAvrestColors.current
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) palette.surfaceElevated else Color.Transparent,
        border = if (isSelected) BorderStroke(1.dp, palette.borderAccent.copy(alpha = 0.6f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag("conversation_item_${conversation.id}"),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (conversation.pinned) Icons.Rounded.PushPin else Icons.Rounded.ChatBubbleOutline,
                contentDescription = null,
                tint = if (isSelected) palette.cyanGlow else palette.textMuted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = conversation.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (isSelected) palette.textPrimary else palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val convLang = ChatLanguageMode.fromCode(conversation.languageCode)
                if (convLang != ChatLanguageMode.AUTO) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = convLang.chipLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) palette.cyanGlow else palette.neonPurple.copy(alpha = 0.85f),
                        maxLines = 1,
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Conversation actions",
                        tint = palette.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = palette.surfaceElevated,
                ) {
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.PushPin, contentDescription = null, tint = palette.neonPurple)
                        },
                        text = {
                            Text(
                                text = if (conversation.pinned) strings.unpinChat else strings.pinChat,
                                color = palette.textPrimary,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, contentDescription = null, tint = palette.cyanGlow)
                        },
                        text = { Text(strings.renameChat, color = palette.textPrimary) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = palette.errorColor)
                        },
                        text = { Text(strings.deleteChat, color = palette.errorColor) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}
