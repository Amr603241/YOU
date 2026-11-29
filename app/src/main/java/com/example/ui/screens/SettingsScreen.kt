package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.example.data.model.InstanceNode
import com.example.data.model.SourceProtocol
import com.example.data.model.SponsorCategory
import com.example.data.model.UserPreferences
import com.example.data.network.SourceStatus
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SponsorGreen

@Composable
fun SettingsScreen(
    userEmail: String,
    userName: String,
    preferences: UserPreferences,
    instances: List<InstanceNode>,
    sourceStatus: SourceStatus,
    isProbingInstances: Boolean,
    onSelectInstance: (InstanceNode) -> Unit,
    onProbeInstances: () -> Unit,
    onUpdateQuality: (String) -> Unit,
    onUpdateSponsorSkip: (Boolean) -> Unit,
    onUpdateSponsorCategories: (List<String>) -> Unit,
    onUpdateSourceProtocol: (String) -> Unit,
    onSaveCustomInstance: (String) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var customUrlInput by remember(preferences.customInstanceUrl) {
        mutableStateOf(preferences.customInstanceUrl)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(
                text = "الإعدادات والمصادر",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        // Account Card
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userName.ifBlank { "حساب جوجل متصل" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        if (userEmail.isNotBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("sign_out_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("خروج")
                    }
                }
            }
        }

        // Source Failover & Instances
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CloudQueue, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("مصادر البث والتبديل التلقائي", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = onProbeInstances,
                            enabled = !isProbingInstances,
                            modifier = Modifier.testTag("probe_instances_button"),
                        ) {
                            if (isProbingInstances) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("فحص السرعة")
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SourceProtocol.entries.forEach { protocol ->
                            FilterChip(
                                selected = preferences.preferredSourceType == protocol.id,
                                onClick = { onUpdateSourceProtocol(protocol.id) },
                                label = {
                                    Text(
                                        when (protocol) {
                                            SourceProtocol.AUTO -> "تلقائي"
                                            SourceProtocol.PIPED -> "Piped"
                                            SourceProtocol.INVIDIOUS -> "Invidious"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("protocol_chip_${protocol.id}"),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = customUrlInput,
                            onValueChange = { customUrlInput = it },
                            label = { Text("رابط خادم مخصص (اختياري)") },
                            placeholder = { Text("https://pipedapi.example.com") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("custom_instance_input"),
                        )
                        Button(
                            onClick = { onSaveCustomInstance(customUrlInput) },
                            modifier = Modifier.testTag("save_custom_instance_button"),
                        ) {
                            Text("حفظ")
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        instances.forEach { node ->
                            val isActive = sourceStatus.activeNode?.url == node.url
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isActive) 1.dp else 0.dp,
                                        color = if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = MaterialTheme.shapes.small,
                                    )
                                    .clickable { onSelectInstance(node) }
                                    .testTag("instance_row_${node.name}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        val healthColor = when (node.healthy) {
                                            true -> SponsorGreen
                                            false -> ErrorRed
                                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(healthColor)
                                        )
                                        Column {
                                            Text(
                                                text = "${node.name} (${node.protocol.name})",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                text = node.url,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (node.latencyMs != null) {
                                            Text(
                                                text = "${node.latencyMs}ms",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                                color = SponsorGreen,
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        if (isActive) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "نشط",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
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

        // Default Quality
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.HighQuality, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("جودة التشغيل الافتراضية", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("auto" to "تلقائي", "1080p" to "1080p", "720p" to "720p", "480p" to "480p", "360p" to "360p")
                            .forEach { (key, label) ->
                                FilterChip(
                                    selected = preferences.preferredQuality == key,
                                    onClick = { onUpdateQuality(key) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("default_quality_$key"),
                                )
                            }
                    }
                }
            }
        }

        // SponsorBlock Settings
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.FastForward, contentDescription = null, tint = SponsorGreen)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("تخطي SponsorBlock التلقائي", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "تخطي المقاطع الإعلانية والمقدمات داخل الفيديو",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = preferences.sponsorSkipEnabled,
                            onCheckedChange = onUpdateSponsorSkip,
                            modifier = Modifier.testTag("sponsor_skip_switch"),
                        )
                    }

                    SponsorCategory.entries.forEach { cat ->
                        val enabled = cat.apiKey in preferences.sponsorCategories
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val updated = if (enabled) {
                                        preferences.sponsorCategories - cat.apiKey
                                    } else {
                                        (preferences.sponsorCategories + cat.apiKey).distinct()
                                    }
                                    onUpdateSponsorCategories(updated)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = enabled,
                                onCheckedChange = { checked ->
                                    val updated = if (checked) {
                                        (preferences.sponsorCategories + cat.apiKey).distinct()
                                    } else {
                                        preferences.sponsorCategories - cat.apiKey
                                    }
                                    onUpdateSponsorCategories(updated)
                                },
                            )
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(cat.badgeColor)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = cat.arabicLabel,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}
