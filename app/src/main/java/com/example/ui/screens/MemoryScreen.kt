package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.model.AiMemoryItem
import com.example.data.model.MemoryCategory
import com.example.data.model.PlanLimits
import com.example.data.model.PlanTier
import com.example.localization.LocalizedStrings
import com.example.ui.theme.LocalAvrestColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    memories: List<AiMemoryItem>,
    planLimits: PlanLimits,
    strings: LocalizedStrings,
    onAddMemory: (String, MemoryCategory) -> Unit,
    onToggleMemory: (String, Boolean) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onOpenPremium: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val palette = LocalAvrestColors.current
    var draft by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(MemoryCategory.PREFERENCE) }
    val atLimit = memories.size >= planLimits.maxMemories

    fun categoryLabel(category: MemoryCategory): String = when (category) {
        MemoryCategory.PREFERENCE -> strings.memoryCatPreference
        MemoryCategory.LANGUAGE -> strings.memoryCatLanguage
        MemoryCategory.STUDY -> strings.memoryCatStudy
        MemoryCategory.WORK -> strings.memoryCatWork
        MemoryCategory.GENERAL -> strings.memoryCatGeneral
    }

    Scaffold(
        containerColor = palette.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.background,
                    titleContentColor = palette.textPrimary,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("memory_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = strings.back,
                            tint = palette.textPrimary,
                        )
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = palette.neonPurple,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = strings.memoryTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Text(
                            text = "${memories.size} / ${planLimits.maxMemories}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (atLimit) palette.errorColor else palette.cyanGlow,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = strings.memorySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                )

                // Add memory composer card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(240) },
                            placeholder = { Text(strings.memoryAddHint, color = palette.textMuted) },
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("memory_input_field"),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MemoryCategory.entries.forEach { category ->
                                val isSelected = category == selectedCategory
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedCategory = category },
                                    label = { Text(categoryLabel(category)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = palette.neonPurple.copy(alpha = 0.22f),
                                        selectedLabelColor = palette.cyanGlow,
                                    ),
                                    modifier = Modifier.testTag("memory_cat_${category.code}"),
                                )
                            }
                        }

                        if (atLimit && planLimits.tier == PlanTier.FREE) {
                            Button(
                                onClick = onOpenPremium,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.accentGradient)
                                    .testTag("memory_upgrade_button"),
                            ) {
                                Icon(Icons.Rounded.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("${strings.upgradeToPremium} • ${PlanLimits.PREMIUM_MONTHLY_PRICE_USD}")
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (draft.isNotBlank()) {
                                        onAddMemory(draft.trim(), selectedCategory)
                                        draft = ""
                                    }
                                },
                                enabled = draft.isNotBlank() && !atLimit,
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
                                    .background(
                                        if (draft.isNotBlank() && !atLimit) palette.accentGradient
                                        else androidx.compose.ui.graphics.SolidColor(palette.surfaceElevated)
                                    )
                                    .testTag("save_memory_button"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.memoryAddButton, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (memories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = strings.memoryEmpty,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(memories, key = { it.id }) { item ->
                            val category = MemoryCategory.fromCode(item.category)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = palette.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (item.enabled) palette.borderAccent.copy(alpha = 0.45f)
                                    else palette.borderSubtle,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = palette.neonPurple.copy(alpha = 0.14f),
                                        ) {
                                            Text(
                                                text = categoryLabel(category),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.cyanGlow,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = item.content,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (item.enabled) palette.textPrimary else palette.textMuted,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = item.enabled,
                                        onCheckedChange = { onToggleMemory(item.id, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = palette.neonPurple,
                                        ),
                                        modifier = Modifier.testTag("toggle_memory_${item.id}"),
                                    )
                                    IconButton(
                                        onClick = { onDeleteMemory(item.id) },
                                        modifier = Modifier.testTag("delete_memory_${item.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = strings.deleteChat,
                                            tint = palette.errorColor,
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
}
