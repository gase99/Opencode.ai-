package com.example.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.agent.LlmProvider
import com.example.agent.ModelInfo
import com.example.ui.PersianText
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.utils.MaskedLogEntry
import com.example.utils.SecureLogger
import com.example.viewmodel.AgentUiState

@Composable
fun ModelsAndSettingsTab(
    uiState: AgentUiState,
    logs: List<MaskedLogEntry>,
    onSelectModel: (ModelInfo) -> Unit,
    onOpenSetup: () -> Unit,
    onClearKeys: () -> Unit,
    onQueueShellCommand: (String) -> Unit,
    onQueueWorkspaceWrite: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var providerFilter by remember { mutableStateOf<LlmProvider?>(null) }
    var shellCommand by rememberSaveable { mutableStateOf("echo test") }
    var localFilePath by rememberSaveable { mutableStateOf("agent_output.txt") }
    var localFileContent by rememberSaveable { mutableStateOf("خروجی تست ایجنت در حالت Build") }

    val visibleModels = remember(uiState.availableModels, providerFilter) {
        if (providerFilter == null) uiState.availableModels
        else uiState.availableModels.filter { it.provider == providerFilter }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // بخش ۱: مدیریت کلیدها و وضعیت اتصال
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(PersianText.KEYS_SECTION_TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                    KeyStatusRow("OpenCode", uiState.openCodeKeyInput, uiState.openCodeConnected)
                    KeyStatusRow("Gemini", uiState.geminiKeyInput, uiState.geminiConnected)
                    KeyStatusRow("GitHub", uiState.gitHubTokenInput, uiState.gitHubConnected)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onOpenSetup,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("edit_keys_button"),
                        ) {
                            Text("ویرایش و اتصال مجدد")
                        }
                        OutlinedButton(
                            onClick = onClearKeys,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("پاکسازی")
                        }
                    }
                }
            }

            // بخش ۲: مرورگر مدل‌های OpenCode و Gemini
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(PersianText.MODELS_SECTION_TITLE, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = providerFilter == null,
                            onClick = { providerFilter = null },
                            label = { Text("همه (${uiState.availableModels.size})") },
                        )
                        FilterChip(
                            selected = providerFilter == LlmProvider.OPENCODE,
                            onClick = { providerFilter = LlmProvider.OPENCODE },
                            label = { Text("OpenCode") },
                        )
                        FilterChip(
                            selected = providerFilter == LlmProvider.GEMINI,
                            onClick = { providerFilter = LlmProvider.GEMINI },
                            label = { Text("Gemini") },
                        )
                    }

                    visibleModels.forEach { model ->
                        val isSelected = model.id == uiState.selectedModelId && model.provider == uiState.selectedProvider
                        Surface(
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectModel(model) },
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = model.id,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = model.provider.displayName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                        if (isSelected) {
                                            Icon(
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "فعال",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                                if (model.contextLength != null || !model.pricingSummary.isNullOrBlank()) {
                                    Text(
                                        text = listOfNotNull(
                                            model.contextLength?.let { "Context: $it" },
                                            model.pricingSummary,
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (model.descriptionFa.isNotBlank()) {
                                    Text(
                                        text = model.descriptionFa,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // بخش ۳: فضای کاری ایزوله و تست دستور Shell (وابسته به حالت Plan/Build)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                        Text(PersianText.WORKSPACE_SECTION_TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "در حالت Plan اجرای دستور و نوشتن فایل مسدود می‌شود؛ در حالت Build پس از تأیید در صف اجرا می‌گردد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = shellCommand,
                            onValueChange = { shellCommand = it },
                            label = { Text("Shell Command") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("shell_command_input"),
                        )
                    }
                    Button(
                        onClick = { onQueueShellCommand(shellCommand) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("run_shell_button"),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ارسال دستور Shell به صف تأیید")
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = localFilePath,
                            onValueChange = { localFilePath = it },
                            label = { Text("مسیر فایل محلی") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    OutlinedTextField(
                        value = localFileContent,
                        onValueChange = { localFileContent = it },
                        label = { Text("محتوای فایل محلی") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = { onQueueWorkspaceWrite(localFilePath, localFileContent) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("write_workspace_file_button"),
                    ) {
                        Text("ذخیره فایل در فضای کاری (صف تأیید)")
                    }

                    if (uiState.workspaceFiles.isNotEmpty()) {
                        Text(
                            text = "فایل‌های موجود در فضای کاری (${uiState.workspaceFiles.size}):",
                            style = MaterialTheme.typography.labelLarge,
                        )
                        uiState.workspaceFiles.forEach { f ->
                            Text(
                                text = "• ${f.name} (${f.sizeBytes} B)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = JetBrainsMonoFamily,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }

            // بخش ۴: لاگ‌های امنیتی ماسک‌شده
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text(PersianText.LOGS_SECTION_TITLE, style = MaterialTheme.typography.titleMedium)
                    }
                    val logText = if (logs.isEmpty()) {
                        "هنوز رویدادی ثبت نشده است."
                    } else {
                        logs.takeLast(20).joinToString("\n") {
                            "[${it.timestamp}] [${it.level}] ${it.tag}: ${it.message}"
                        }
                    }
                    LtrCodeBlock(code = logText, title = "Masked Security Logs")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun KeyStatusRow(name: String, rawKey: String, connected: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Text(
            text = "${SecureLogger.maskSecret(rawKey)} • ${if (connected) "معتبر" else "تنظیم‌نشده"}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = JetBrainsMonoFamily,
            color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
