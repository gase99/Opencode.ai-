package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.PersianText
import com.example.ui.components.ChatTab
import com.example.ui.components.ConnectionScreen
import com.example.ui.components.GitHubTab
import com.example.ui.components.ModelsAndSettingsTab
import com.example.ui.components.RtlRoot
import com.example.ui.theme.CodeAgentTheme
import com.example.viewmodel.AgentViewModel
import com.example.viewmodel.AppDestination

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CodeAgentTheme {
                RtlRoot {
                    CodeAgentApp()
                }
            }
        }
    }
}

@Composable
fun CodeAgentApp(
    viewModel: AgentViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    if (!uiState.isSetupCompleted) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
            ConnectionScreen(
                uiState = uiState,
                onOpenCodeKeyChange = viewModel::onOpenCodeKeyChange,
                onGeminiKeyChange = viewModel::onGeminiKeyChange,
                onGitHubTokenChange = viewModel::onGitHubTokenChange,
                onConnectClick = viewModel::connectAndLoadModels,
                onPreviewModeClick = viewModel::enterOfflinePreview,
                modifier = Modifier.padding(innerPadding),
            )
        }
        return
    }

    if (uiState.activeTab != AppDestination.CHAT) {
        BackHandler { viewModel.selectTab(AppDestination.CHAT) }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        NavDestinations.forEach { item ->
                            val selected = uiState.activeTab == item.destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.destination) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail {
                        NavDestinations.forEach { item ->
                            val selected = uiState.activeTab == item.destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(item.destination) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (uiState.activeTab) {
                        AppDestination.CHAT -> ChatTab(
                            uiState = uiState,
                            onModeSelect = viewModel::setAgentMode,
                            onSelectModel = viewModel::selectModel,
                            onSendMessage = viewModel::sendChatMessage,
                            onApproveAction = viewModel::approveAction,
                            onRejectAction = viewModel::rejectAction,
                            onNewSession = viewModel::createNewSession,
                            onSwitchSession = viewModel::switchSession,
                            onDeleteSession = viewModel::deleteSession,
                            onQuickShellTest = viewModel::queueShellCommand,
                            onQuickWorkspaceTest = viewModel::queueWorkspaceWrite,
                        )
                        AppDestination.GITHUB -> GitHubTab(
                            uiState = uiState,
                            onRefreshRepos = viewModel::refreshRepos,
                            onConnectRepo = viewModel::connectRepo,
                            onDisconnectRepo = viewModel::disconnectRepo,
                            onOpenDir = viewModel::loadRepoContents,
                            onOpenFile = viewModel::openRepoFile,
                            onCloseFile = viewModel::closeOpenedRepoFile,
                            onQueueFileAndPr = viewModel::queueGitHubFileAndPr,
                            onQueueCreateIssue = viewModel::queueCreateIssue,
                            onOpenSetup = viewModel::reopenSetup,
                        )
                        AppDestination.MODELS -> ModelsAndSettingsTab(
                            uiState = uiState,
                            logs = logs,
                            onSelectModel = viewModel::selectModel,
                            onOpenSetup = viewModel::reopenSetup,
                            onClearKeys = viewModel::clearAllKeys,
                            onQueueShellCommand = viewModel::queueShellCommand,
                            onQueueWorkspaceWrite = viewModel::queueWorkspaceWrite,
                        )
                    }
                }
            }
        }
    }
}

private data class NavItem(
    val destination: AppDestination,
    val label: String,
    val selectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val unselectedIcon: androidx.compose.ui.graphics.vector.ImageVector,
    val testTag: String,
)

private val NavDestinations = listOf(
    NavItem(
        destination = AppDestination.CHAT,
        label = PersianText.TAB_CHAT,
        selectedIcon = Icons.Filled.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        testTag = "nav_chat",
    ),
    NavItem(
        destination = AppDestination.GITHUB,
        label = PersianText.TAB_GITHUB,
        selectedIcon = Icons.Filled.Code,
        unselectedIcon = Icons.Outlined.Code,
        testTag = "nav_github",
    ),
    NavItem(
        destination = AppDestination.MODELS,
        label = PersianText.TAB_MODELS,
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_models",
    ),
)
