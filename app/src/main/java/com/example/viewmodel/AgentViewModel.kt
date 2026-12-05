package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.AccessController
import com.example.agent.ActionType
import com.example.agent.AgentMode
import com.example.agent.AgentOrchestrator
import com.example.agent.AgentSession
import com.example.agent.ChatMessage
import com.example.agent.ClientFactory
import com.example.agent.GeminiClient
import com.example.agent.GitHubContentItem
import com.example.agent.GitHubFileContent
import com.example.agent.GitHubIssue
import com.example.agent.GitHubPullRequest
import com.example.agent.GitHubRepo
import com.example.agent.GitHubTools
import com.example.agent.LlmProvider
import com.example.agent.MessageRole
import com.example.agent.ModelInfo
import com.example.agent.ParsedToolIntent
import com.example.agent.PendingAction
import com.example.agent.PreferencesRepository
import com.example.agent.SessionRepository
import com.example.agent.WorkspaceFile
import com.example.agent.WorkspaceSandbox
import com.example.utils.AgentPermissionException
import com.example.utils.AgentValidationException
import com.example.utils.MaskedLogEntry
import com.example.utils.SecureLogger
import com.example.utils.Validators
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class AppDestination {
    CHAT,
    GITHUB,
    MODELS,
}

data class AgentUiState(
    val isSetupCompleted: Boolean = false,
    val activeTab: AppDestination = AppDestination.CHAT,
    val openCodeKeyInput: String = "",
    val geminiKeyInput: String = "",
    val gitHubTokenInput: String = "",
    val isConnecting: Boolean = false,
    val connectionBannerMessage: String? = null,
    val connectionError: String? = null,
    val openCodeConnected: Boolean = false,
    val geminiConnected: Boolean = false,
    val gitHubConnected: Boolean = false,
    val availableModels: List<ModelInfo> = GeminiClient.CURATED_MODELS,
    val selectedProvider: LlmProvider = LlmProvider.GEMINI,
    val selectedModelId: String = "gemini-4-hydrogen",
    val agentMode: AgentMode = AgentMode.PLAN,
    val sessions: List<AgentSession> = emptyList(),
    val activeSessionId: String = "",
    val isSendingChat: Boolean = false,
    val pendingActions: List<PendingAction> = emptyList(),
    val executingActionId: String? = null,
    val repos: List<GitHubRepo> = emptyList(),
    val isLoadingGitHub: Boolean = false,
    val gitHubError: String? = null,
    val connectedRepo: GitHubRepo? = null,
    val currentRepoPath: String = "",
    val repoContents: List<GitHubContentItem> = emptyList(),
    val openedRepoFile: GitHubFileContent? = null,
    val repoIssues: List<GitHubIssue> = emptyList(),
    val repoPullRequests: List<GitHubPullRequest> = emptyList(),
    val workspaceFiles: List<WorkspaceFile> = emptyList(),
    val snackbarMessage: String? = null,
) {
    val activeSession: AgentSession?
        get() = sessions.firstOrNull { it.session_id == activeSessionId }

    val selectedModel: ModelInfo?
        get() = availableModels.firstOrNull { it.id == selectedModelId && it.provider == selectedProvider }
            ?: availableModels.firstOrNull { it.id == selectedModelId }
}

class AgentViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application)
    private val sessionRepo = SessionRepository(application)
    private val workspace = WorkspaceSandbox(application)

    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    val logs: StateFlow<List<MaskedLogEntry>> = SecureLogger.logs

    init {
        viewModelScope.launch {
            val creds = prefsRepo.credentialsFlow.first()
            val loadedSessions = sessionRepo.loadSessions()
            val initialSessions = if (loadedSessions.isEmpty()) {
                val created = sessionRepo.createNewSession(
                    mode = AgentMode.PLAN,
                    modelId = creds.selectedModelId,
                    provider = creds.selectedProvider,
                )
                sessionRepo.saveSessions(listOf(created))
                listOf(created)
            } else {
                loadedSessions
            }
            val targetSession = initialSessions.firstOrNull { it.session_id == creds.activeSessionId }
                ?: initialSessions.first()
            val hasAnyKey = creds.openCodeKey.isNotBlank() ||
                creds.geminiKey.isNotBlank() ||
                creds.gitHubToken.isNotBlank()

            val initialMode = if (targetSession.mode == AgentMode.BUILD.id) AgentMode.BUILD else AgentMode.PLAN
            val initialProvider = runCatching { LlmProvider.valueOf(targetSession.provider) }
                .getOrDefault(creds.selectedProvider)

            _uiState.update {
                it.copy(
                    isSetupCompleted = hasAnyKey,
                    openCodeKeyInput = creds.openCodeKey,
                    geminiKeyInput = creds.geminiKey,
                    gitHubTokenInput = creds.gitHubToken,
                    selectedProvider = initialProvider,
                    selectedModelId = targetSession.model.ifBlank { creds.selectedModelId },
                    agentMode = initialMode,
                    sessions = initialSessions,
                    activeSessionId = targetSession.session_id,
                    geminiConnected = Validators.validateGeminiKey(creds.geminiKey).isValid,
                    openCodeConnected = Validators.validateOpenCodeKey(creds.openCodeKey).isValid,
                    gitHubConnected = Validators.validateGitHubToken(creds.gitHubToken).isValid,
                )
            }
            refreshWorkspaceFiles()
        }
    }

    fun onOpenCodeKeyChange(value: String) {
        _uiState.update { it.copy(openCodeKeyInput = value, connectionError = null) }
    }

    fun onGeminiKeyChange(value: String) {
        _uiState.update { it.copy(geminiKeyInput = value, connectionError = null) }
    }

    fun onGitHubTokenChange(value: String) {
        _uiState.update { it.copy(gitHubTokenInput = value, connectionError = null) }
    }

    fun selectTab(tab: AppDestination) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun reopenSetup() {
        _uiState.update { it.copy(isSetupCompleted = false, connectionError = null) }
    }

    fun enterOfflinePreview() {
        _uiState.update {
            it.copy(
                isSetupCompleted = true,
                connectionBannerMessage = "حالت پیش‌نمایش فعال شد؛ کلیدها را می‌توانید در تب «مدل‌ها و تنظیمات» وارد کنید.",
            )
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun connectAndLoadModels() {
        val state = _uiState.value
        val ocKey = state.openCodeKeyInput.trim()
        val gmKey = state.geminiKeyInput.trim()
        val ghToken = state.gitHubTokenInput.trim()

        if (ocKey.isEmpty() && gmKey.isEmpty() && ghToken.isEmpty()) {
            _uiState.update {
                it.copy(connectionError = "حداقل یکی از کلیدهای OpenCode، Gemini یا GitHub را وارد کنید.")
            }
            return
        }

        if (ocKey.isNotEmpty()) {
            val check = Validators.validateOpenCodeKey(ocKey)
            if (!check.isValid) {
                _uiState.update { it.copy(connectionError = check.errorMessage) }
                return
            }
        }
        if (gmKey.isNotEmpty()) {
            val check = Validators.validateGeminiKey(gmKey)
            if (!check.isValid) {
                _uiState.update { it.copy(connectionError = check.errorMessage) }
                return
            }
        }
        if (ghToken.isNotEmpty()) {
            val check = Validators.validateGitHubToken(ghToken)
            if (!check.isValid) {
                _uiState.update { it.copy(connectionError = check.errorMessage) }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    connectionError = null,
                    connectionBannerMessage = null,
                )
            }
            prefsRepo.saveKeys(ocKey, gmKey, ghToken)

            val combinedModels = mutableListOf<ModelInfo>()
            val statusNotes = mutableListOf<String>()
            var ocOk = false
            var gmOk = false
            var ghOk = false
            val errors = mutableListOf<String>()

            if (ocKey.isNotEmpty()) {
                try {
                    val client = ClientFactory.create(LlmProvider.OPENCODE, ocKey, gmKey)
                    val ocModels = client.listModels()
                    combinedModels.addAll(ocModels)
                    ocOk = true
                    statusNotes.add("OpenCode (${ocModels.size} مدل)")
                } catch (e: Exception) {
                    errors.add(e.message ?: "خطا در اتصال به OpenCode")
                }
            }

            if (gmKey.isNotEmpty()) {
                gmOk = true
                statusNotes.add("Gemini (${GeminiClient.CURATED_MODELS.size} مدل)")
            }
            combinedModels.addAll(GeminiClient.CURATED_MODELS)

            var loadedRepos = state.repos
            if (ghToken.isNotEmpty()) {
                try {
                    val gh = GitHubTools(ghToken)
                    loadedRepos = gh.listRepos()
                    ghOk = true
                    statusNotes.add("GitHub (${loadedRepos.size} مخزن)")
                } catch (e: Exception) {
                    errors.add(e.message ?: "خطا در اتصال به GitHub")
                }
            }

            val defaultSelected = when {
                ocOk && combinedModels.any { it.provider == LlmProvider.OPENCODE } ->
                    combinedModels.first { it.provider == LlmProvider.OPENCODE }
                gmOk -> GeminiClient.CURATED_MODELS.first()
                else -> combinedModels.first()
            }

            prefsRepo.saveSelection(defaultSelected.provider, defaultSelected.id)

            val allFailed = errors.isNotEmpty() && !ocOk && !gmOk && !ghOk
            _uiState.update {
                it.copy(
                    isConnecting = false,
                    isSetupCompleted = !allFailed,
                    openCodeConnected = ocOk,
                    geminiConnected = gmOk,
                    gitHubConnected = ghOk,
                    availableModels = combinedModels.distinctBy { m -> "${m.provider.name}:${m.id}" },
                    selectedProvider = defaultSelected.provider,
                    selectedModelId = defaultSelected.id,
                    repos = loadedRepos,
                    connectionError = if (errors.isNotEmpty()) errors.joinToString("\n") else null,
                    connectionBannerMessage = if (statusNotes.isNotEmpty()) {
                        "متصل شد: ${statusNotes.joinToString(" • ")}"
                    } else null,
                    snackbarMessage = if (errors.isNotEmpty() && !allFailed) {
                        errors.first()
                    } else if (statusNotes.isNotEmpty()) {
                        "اتصال با موفقیت برقرار شد."
                    } else null,
                )
            }
        }
    }

    fun setAgentMode(mode: AgentMode) {
        _uiState.update { state ->
            val updatedSessions = state.sessions.map { s ->
                if (s.session_id == state.activeSessionId) s.copy(mode = mode.id) else s
            }
            viewModelScope.launch { sessionRepo.saveSessions(updatedSessions) }
            state.copy(
                agentMode = mode,
                sessions = updatedSessions,
                snackbarMessage = if (mode == AgentMode.PLAN) {
                    "حالت Plan فعال شد (فقط خواندن؛ عملیات نوشتن مسدود است)."
                } else {
                    "حالت Build فعال شد (عملیات تغییر پس از تأیید شما اجرا می‌شوند)."
                },
            )
        }
    }

    fun selectModel(model: ModelInfo) {
        viewModelScope.launch {
            prefsRepo.saveSelection(model.provider, model.id)
        }
        _uiState.update { state ->
            val updatedSessions = state.sessions.map { s ->
                if (s.session_id == state.activeSessionId) {
                    s.copy(model = model.id, provider = model.provider.name)
                } else s
            }
            viewModelScope.launch { sessionRepo.saveSessions(updatedSessions) }
            state.copy(
                selectedProvider = model.provider,
                selectedModelId = model.id,
                sessions = updatedSessions,
                snackbarMessage = "مدل فعال به ${model.id} (${model.provider.displayName}) تغییر یافت.",
            )
        }
    }

    fun createNewSession() {
        val state = _uiState.value
        val newSession = sessionRepo.createNewSession(
            mode = state.agentMode,
            modelId = state.selectedModelId,
            provider = state.selectedProvider,
            connectedRepo = state.connectedRepo?.fullName,
            title = "نشست #${state.sessions.size + 1}",
        )
        val updated = listOf(newSession) + state.sessions
        viewModelScope.launch {
            sessionRepo.saveSessions(updated)
            prefsRepo.saveActiveSessionId(newSession.session_id)
        }
        _uiState.update {
            it.copy(
                sessions = updated,
                activeSessionId = newSession.session_id,
                pendingActions = emptyList(),
            )
        }
    }

    fun switchSession(sessionId: String) {
        val target = _uiState.value.sessions.firstOrNull { it.session_id == sessionId } ?: return
        val mode = if (target.mode == AgentMode.BUILD.id) AgentMode.BUILD else AgentMode.PLAN
        val provider = runCatching { LlmProvider.valueOf(target.provider) }
            .getOrDefault(_uiState.value.selectedProvider)
        viewModelScope.launch { prefsRepo.saveActiveSessionId(sessionId) }
        _uiState.update {
            it.copy(
                activeSessionId = sessionId,
                agentMode = mode,
                selectedProvider = provider,
                selectedModelId = target.model.ifBlank { it.selectedModelId },
                pendingActions = emptyList(),
            )
        }
    }

    fun deleteSession(sessionId: String) {
        val current = _uiState.value.sessions
        if (current.size <= 1) {
            _uiState.update { it.copy(snackbarMessage = "حداقل یک نشست باید باقی بماند.") }
            return
        }
        val remaining = current.filterNot { it.session_id == sessionId }
        val nextActive = if (_uiState.value.activeSessionId == sessionId) {
            remaining.first().session_id
        } else {
            _uiState.value.activeSessionId
        }
        viewModelScope.launch {
            sessionRepo.saveSessions(remaining)
            prefsRepo.saveActiveSessionId(nextActive)
        }
        _uiState.update { it.copy(sessions = remaining, activeSessionId = nextActive) }
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _uiState.value.isSendingChat) return

        val state = _uiState.value
        val userMsg = ChatMessage(
            role = MessageRole.USER.apiValue,
            content = text,
            timestamp = SessionRepository.currentTimeShort(),
        )
        appendMessageToActiveSession(userMsg, updateTitleFromFirst = true)

        viewModelScope.launch {
            _uiState.update { it.copy(isSendingChat = true) }
            try {
                val active = _uiState.value
                val client = ClientFactory.create(
                    provider = active.selectedProvider,
                    openCodeApiKey = active.openCodeKeyInput,
                    geminiApiKey = active.geminiKeyInput,
                )
                val systemPrompt = AgentOrchestrator.buildSystemPrompt(
                    mode = active.agentMode,
                    connectedRepo = active.connectedRepo,
                )
                val history = active.activeSession?.messages.orEmpty()
                val rawResponse = client.chat(
                    model = active.selectedModelId,
                    messages = history,
                    systemPrompt = systemPrompt,
                )
                val intents = AgentOrchestrator.parseToolIntents(rawResponse)
                val cleanText = AgentOrchestrator.stripToolBlocks(rawResponse)
                    .ifBlank { "درخواست بررسی شد و عملیات پیشنهادی آماده گردید." }

                appendMessageToActiveSession(
                    ChatMessage(
                        role = MessageRole.ASSISTANT.apiValue,
                        content = cleanText,
                        timestamp = SessionRepository.currentTimeShort(),
                    ),
                )

                handleParsedToolIntents(intents)
            } catch (e: AgentValidationException) {
                appendErrorMessage(e.message ?: "خطای اعتبارسنجی کلید API.")
            } catch (e: Exception) {
                appendErrorMessage(e.message ?: "خطا در دریافت پاسخ از مدل هوش مصنوعی.")
            } finally {
                _uiState.update { it.copy(isSendingChat = false) }
            }
        }
    }

    private suspend fun handleParsedToolIntents(intents: List<ParsedToolIntent>) {
        if (intents.isEmpty()) return
        val state = _uiState.value
        val accessController = AccessController(state.agentMode)

        for (intent in intents) {
            if (AgentOrchestrator.isReadOnlyTool(intent.tool)) {
                val resultText = executeReadOnlyIntent(intent)
                appendMessageToActiveSession(
                    ChatMessage(
                        role = MessageRole.TOOL.apiValue,
                        content = resultText,
                        timestamp = SessionRepository.currentTimeShort(),
                        toolName = intent.tool,
                    ),
                )
            } else {
                val pending = AgentOrchestrator.toPendingAction(intent, state.connectedRepo) ?: continue
                if (!accessController.canWrite() || !accessController.canExecuteShell()) {
                    try {
                        if (pending.type == ActionType.SHELL_EXECUTE) {
                            accessController.requireExecuteShell(pending.params["command"].orEmpty())
                        } else {
                            accessController.requireWrite(pending.titleFa)
                        }
                    } catch (e: AgentPermissionException) {
                        appendErrorMessage(e.message ?: "عملیات در حالت Plan مسدود شد.")
                    }
                } else {
                    _uiState.update { it.copy(pendingActions = it.pendingActions + pending) }
                }
            }
        }
    }

    private suspend fun executeReadOnlyIntent(intent: ParsedToolIntent): String {
        val state = _uiState.value
        val owner = intent.params["owner"]?.takeIf { it.isNotBlank() } ?: state.connectedRepo?.owner.orEmpty()
        val repo = intent.params["repo"]?.takeIf { it.isNotBlank() } ?: state.connectedRepo?.name.orEmpty()

        return try {
            when (intent.tool) {
                "workspace_list" -> {
                    val files = workspace.listFiles()
                    if (files.isEmpty()) "فضای کاری محلی خالی است."
                    else "فایل‌های فضای کاری:\n" + files.joinToString("\n") { "- ${it.name} (${it.sizeBytes} بایت)" }
                }
                "workspace_read_file" -> {
                    val path = intent.params["path"].orEmpty()
                    "محتوای فایل محلی «$path»:\n```\n${workspace.readFile(path)}\n```"
                }
                "github_read_file" -> {
                    val gh = GitHubTools(state.gitHubTokenInput)
                    val path = intent.params["path"].orEmpty()
                    val ref = intent.params["ref"]?.takeIf { it.isNotBlank() }
                    val file = gh.getFileContent(owner, repo, path, ref)
                    "محتوای فایل GitHub (${file.path}):\n```\n${file.decodedContent.take(3000)}\n```"
                }
                "github_list_contents" -> {
                    val gh = GitHubTools(state.gitHubTokenInput)
                    val path = intent.params["path"].orEmpty()
                    val items = gh.listContents(owner, repo, path)
                    "فهرست مسیر «/${path}» در $owner/$repo:\n" +
                        items.joinToString("\n") { "- [${it.type}] ${it.path}" }
                }
                "github_list_issues" -> {
                    val gh = GitHubTools(state.gitHubTokenInput)
                    val issues = gh.listIssues(owner, repo)
                    if (issues.isEmpty()) "هیچ Issue بازی در $owner/$repo وجود ندارد."
                    else issues.joinToString("\n") { "#${it.number}: ${it.title} (${it.author})" }
                }
                "github_list_prs" -> {
                    val gh = GitHubTools(state.gitHubTokenInput)
                    val prs = gh.listPullRequests(owner, repo)
                    if (prs.isEmpty()) "هیچ Pull Request بازی در $owner/$repo وجود ندارد."
                    else prs.joinToString("\n") { "#${it.number}: ${it.title} (${it.headRef} -> ${it.baseRef})" }
                }
                else -> "ابزار خواندنی ناشناخته: ${intent.tool}"
            }
        } catch (e: Exception) {
            "خطا در اجرای ابزار ${intent.tool}: ${e.message}"
        }
    }

    fun approveAction(actionId: String) {
        val state = _uiState.value
        val action = state.pendingActions.firstOrNull { it.id == actionId } ?: return
        val accessController = AccessController(state.agentMode)

        viewModelScope.launch {
            _uiState.update { it.copy(executingActionId = actionId) }
            try {
                val resultMessage = executeWriteAction(action, accessController, state)
                _uiState.update { current ->
                    current.copy(
                        pendingActions = current.pendingActions.filterNot { it.id == actionId },
                        executingActionId = null,
                        snackbarMessage = "عملیات با موفقیت اجرا شد.",
                    )
                }
                appendMessageToActiveSession(
                    ChatMessage(
                        role = MessageRole.TOOL.apiValue,
                        content = resultMessage,
                        timestamp = SessionRepository.currentTimeShort(),
                        toolName = action.titleFa,
                    ),
                )
                refreshWorkspaceFiles()
                if (state.connectedRepo != null && state.gitHubTokenInput.isNotBlank()) {
                    loadIssuesAndPrs()
                }
            } catch (e: AgentPermissionException) {
                _uiState.update { it.copy(executingActionId = null) }
                appendErrorMessage(e.message ?: "خطای مجوز دسترسی.")
            } catch (e: Exception) {
                _uiState.update { it.copy(executingActionId = null) }
                appendErrorMessage(e.message ?: "خطا در اجرای عملیات.")
            }
        }
    }

    fun rejectAction(actionId: String) {
        val action = _uiState.value.pendingActions.firstOrNull { it.id == actionId } ?: return
        _uiState.update { state ->
            state.copy(
                pendingActions = state.pendingActions.filterNot { it.id == actionId },
                snackbarMessage = "عملیات لغو شد.",
            )
        }
        appendMessageToActiveSession(
            ChatMessage(
                role = MessageRole.TOOL.apiValue,
                content = "عملیات «${action.summaryFa}» توسط کاربر رد شد.",
                timestamp = SessionRepository.currentTimeShort(),
                toolName = "لغو عملیات",
            ),
        )
    }

    private suspend fun executeWriteAction(
        action: PendingAction,
        accessController: AccessController,
        state: AgentUiState,
    ): String {
        val ghToken = state.gitHubTokenInput
        return when (action.type) {
            ActionType.WORKSPACE_WRITE_FILE -> {
                val path = action.params["path"].orEmpty()
                val content = action.params["content"] ?: action.previewCode.orEmpty()
                workspace.writeFile(path, content, accessController)
            }
            ActionType.SHELL_EXECUTE -> {
                val cmd = action.params["command"] ?: action.previewCode.orEmpty()
                val out = workspace.executeShell(cmd, accessController)
                "خروجی دستور `$cmd`:\n```\n$out\n```"
            }
            ActionType.GITHUB_CREATE_BRANCH -> {
                val gh = GitHubTools(ghToken)
                val owner = action.params["owner"].orEmpty()
                val repo = action.params["repo"].orEmpty()
                val newBranch = action.params["new_branch"].orEmpty()
                val baseBranch = action.params["base_branch"] ?: "main"
                gh.createBranch(owner, repo, newBranch, baseBranch, accessController)
                "شاخه جدید «$newBranch» از روی «$baseBranch» در مخزن $owner/$repo ایجاد شد."
            }
            ActionType.GITHUB_WRITE_FILE -> {
                val gh = GitHubTools(ghToken)
                val owner = action.params["owner"].orEmpty()
                val repo = action.params["repo"].orEmpty()
                val branch = action.params["branch"] ?: "agent/update"
                val baseBranch = action.params["base_branch"] ?: state.connectedRepo?.defaultBranch ?: "main"
                val path = action.params["path"].orEmpty()
                val content = action.params["content"] ?: action.previewCode.orEmpty()
                val msg = action.params["message"] ?: "به‌روزرسانی فایل $path توسط ایجنت"
                val createPrAfter = action.params["create_pr"] == "true"

                if (branch != baseBranch) {
                    runCatching {
                        gh.createBranch(owner, repo, branch, baseBranch, accessController)
                    }
                }
                val commitSha = gh.createOrUpdateFile(
                    owner = owner,
                    repo = repo,
                    path = path,
                    content = content,
                    commitMessage = msg,
                    branch = branch,
                    accessController = accessController,
                )
                if (createPrAfter) {
                    val prTitle = action.params["pr_title"] ?: msg
                    val prBody = action.params["pr_body"] ?: "تغییرات ایجادشده توسط ایجنت کد در شاخه `$branch`."
                    val pr = gh.createPullRequest(owner, repo, prTitle, prBody, branch, baseBranch, accessController)
                    "فایل «$path» در شاخه «$branch» ذخیره شد (${commitSha.take(7)}) و Pull Request #${pr.number} با موفقیت ارسال گردید:\n${pr.htmlUrl}"
                } else {
                    "فایل «$path» در شاخه «$branch» ذخیره شد (Commit: ${commitSha.take(7)})."
                }
            }
            ActionType.GITHUB_CREATE_PR -> {
                val gh = GitHubTools(ghToken)
                val pr = gh.createPullRequest(
                    owner = action.params["owner"].orEmpty(),
                    repo = action.params["repo"].orEmpty(),
                    title = action.params["title"].orEmpty(),
                    body = action.params["body"].orEmpty(),
                    head = action.params["head"].orEmpty(),
                    base = action.params["base"] ?: "main",
                    accessController = accessController,
                )
                "Pull Request #${pr.number} با عنوان «${pr.title}» ایجاد شد:\n${pr.htmlUrl}"
            }
            ActionType.GITHUB_CREATE_ISSUE -> {
                val gh = GitHubTools(ghToken)
                val issue = gh.createIssue(
                    owner = action.params["owner"].orEmpty(),
                    repo = action.params["repo"].orEmpty(),
                    title = action.params["title"].orEmpty(),
                    body = action.params["body"].orEmpty(),
                    accessController = accessController,
                )
                "Issue #${issue.number} با عنوان «${issue.title}» ایجاد شد:\n${issue.htmlUrl}"
            }
            ActionType.GITHUB_UPDATE_ISSUE -> {
                val gh = GitHubTools(ghToken)
                val num = action.params["issue_number"]?.toIntOrNull()
                    ?: throw AgentValidationException("شماره Issue نامعتبر است.")
                val issue = gh.updateIssue(
                    owner = action.params["owner"].orEmpty(),
                    repo = action.params["repo"].orEmpty(),
                    issueNumber = num,
                    title = action.params["title"],
                    body = action.params["body"],
                    state = action.params["state"],
                    accessController = accessController,
                )
                "Issue #${issue.number} به‌روزرسانی شد (وضعیت: ${issue.state})."
            }
        }
    }

    // --- GitHub UI actions ---

    fun refreshRepos() {
        val token = _uiState.value.gitHubTokenInput.trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGitHub = true, gitHubError = null) }
            try {
                val gh = GitHubTools(token)
                val repos = gh.listRepos()
                _uiState.update {
                    it.copy(isLoadingGitHub = false, repos = repos, gitHubConnected = true)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoadingGitHub = false, gitHubError = e.message ?: "خطا در دریافت مخازن GitHub")
                }
            }
        }
    }

    fun connectRepo(repo: GitHubRepo) {
        _uiState.update { state ->
            val updatedSessions = state.sessions.map { s ->
                if (s.session_id == state.activeSessionId) s.copy(connected_repo = repo.fullName) else s
            }
            viewModelScope.launch { sessionRepo.saveSessions(updatedSessions) }
            state.copy(
                connectedRepo = repo,
                currentRepoPath = "",
                openedRepoFile = null,
                sessions = updatedSessions,
                snackbarMessage = "مخزن ${repo.fullName} به ایجنت متصل شد.",
            )
        }
        loadRepoContents("")
        loadIssuesAndPrs()
    }

    fun disconnectRepo() {
        _uiState.update {
            it.copy(
                connectedRepo = null,
                repoContents = emptyList(),
                openedRepoFile = null,
                repoIssues = emptyList(),
                repoPullRequests = emptyList(),
            )
        }
    }

    fun loadRepoContents(path: String) {
        val repo = _uiState.value.connectedRepo ?: return
        val token = _uiState.value.gitHubTokenInput.trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGitHub = true, gitHubError = null, openedRepoFile = null) }
            try {
                val gh = GitHubTools(token)
                val items = gh.listContents(repo.owner, repo.name, path, repo.defaultBranch)
                _uiState.update {
                    it.copy(
                        isLoadingGitHub = false,
                        currentRepoPath = path,
                        repoContents = items.sortedWith(compareBy<GitHubContentItem> { it.type != "dir" }.thenBy { it.name }),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoadingGitHub = false, gitHubError = e.message ?: "خطا در خواندن محتوای مخزن")
                }
            }
        }
    }

    fun openRepoFile(path: String) {
        val repo = _uiState.value.connectedRepo ?: return
        val token = _uiState.value.gitHubTokenInput.trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGitHub = true, gitHubError = null) }
            try {
                val gh = GitHubTools(token)
                val file = gh.getFileContent(repo.owner, repo.name, path, repo.defaultBranch)
                _uiState.update { it.copy(isLoadingGitHub = false, openedRepoFile = file) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoadingGitHub = false, gitHubError = e.message ?: "خطا در خواندن فایل")
                }
            }
        }
    }

    fun closeOpenedRepoFile() {
        _uiState.update { it.copy(openedRepoFile = null) }
    }

    fun loadIssuesAndPrs() {
        val repo = _uiState.value.connectedRepo ?: return
        val token = _uiState.value.gitHubTokenInput.trim()
        viewModelScope.launch {
            try {
                val gh = GitHubTools(token)
                val issues = gh.listIssues(repo.owner, repo.name, "open")
                val prs = gh.listPullRequests(repo.owner, repo.name, "open")
                _uiState.update { it.copy(repoIssues = issues, repoPullRequests = prs) }
            } catch (e: Exception) {
                _uiState.update { it.copy(gitHubError = e.message) }
            }
        }
    }

    fun queueGitHubFileAndPr(
        filePath: String,
        newBranch: String,
        content: String,
        commitMessage: String,
        openPr: Boolean,
        prTitle: String,
    ) {
        val state = _uiState.value
        val repo = state.connectedRepo ?: return
        val accessController = AccessController(state.agentMode)
        try {
            accessController.requireWrite("ایجاد فایل و ارسال PR در GitHub")
            val pending = PendingAction(
                type = ActionType.GITHUB_WRITE_FILE,
                titleFa = if (openPr) "ایجاد فایل در شاخه جدید + ارسال Pull Request" else ActionType.GITHUB_WRITE_FILE.titleFa,
                summaryFa = "ذخیره «$filePath» در شاخه «$newBranch» (مخزن ${repo.fullName})${if (openPr) " و ارسال PR به «${repo.defaultBranch}»" else ""}",
                previewCode = content,
                params = mapOf(
                    "owner" to repo.owner,
                    "repo" to repo.name,
                    "path" to filePath.trim(),
                    "branch" to newBranch.trim(),
                    "base_branch" to repo.defaultBranch,
                    "content" to content,
                    "message" to commitMessage.ifBlank { "Update $filePath" },
                    "create_pr" to openPr.toString(),
                    "pr_title" to prTitle.ifBlank { commitMessage },
                ),
            )
            _uiState.update {
                it.copy(
                    pendingActions = it.pendingActions + pending,
                    activeTab = AppDestination.CHAT,
                    snackbarMessage = "تغییرات به صف تأیید در تب گفتگو اضافه شد.",
                )
            }
        } catch (e: AgentPermissionException) {
            _uiState.update { it.copy(gitHubError = e.message, snackbarMessage = e.message) }
            appendErrorMessage(e.message ?: "عملیات در حالت Plan مسدود است.")
        }
    }

    fun queueCreateIssue(title: String, body: String) {
        val state = _uiState.value
        val repo = state.connectedRepo ?: return
        val accessController = AccessController(state.agentMode)
        try {
            accessController.requireWrite("ایجاد Issue در GitHub")
            val pending = PendingAction(
                type = ActionType.GITHUB_CREATE_ISSUE,
                titleFa = ActionType.GITHUB_CREATE_ISSUE.titleFa,
                summaryFa = "ایجاد Issue جدید با عنوان «$title» در ${repo.fullName}",
                previewCode = body,
                params = mapOf(
                    "owner" to repo.owner,
                    "repo" to repo.name,
                    "title" to title.trim(),
                    "body" to body.trim(),
                ),
            )
            _uiState.update {
                it.copy(
                    pendingActions = it.pendingActions + pending,
                    activeTab = AppDestination.CHAT,
                    snackbarMessage = "ایجاد Issue به صف تأیید اضافه شد.",
                )
            }
        } catch (e: AgentPermissionException) {
            _uiState.update { it.copy(gitHubError = e.message, snackbarMessage = e.message) }
        }
    }

    fun queueShellCommand(command: String) {
        val state = _uiState.value
        val accessController = AccessController(state.agentMode)
        try {
            accessController.requireExecuteShell(command)
            val pending = PendingAction(
                type = ActionType.SHELL_EXECUTE,
                titleFa = ActionType.SHELL_EXECUTE.titleFa,
                summaryFa = "اجرای دستور «$command» در فضای کاری Build",
                previewCode = command,
                params = mapOf("command" to command.trim()),
            )
            _uiState.update {
                it.copy(
                    pendingActions = it.pendingActions + pending,
                    activeTab = AppDestination.CHAT,
                    snackbarMessage = "دستور Shell در صف تأیید قرار گرفت.",
                )
            }
        } catch (e: AgentPermissionException) {
            _uiState.update { it.copy(snackbarMessage = e.message) }
            appendErrorMessage(e.message ?: "اجرای دستور در حالت Plan مسدود شد.")
        }
    }

    fun queueWorkspaceWrite(path: String, content: String) {
        val state = _uiState.value
        val accessController = AccessController(state.agentMode)
        try {
            accessController.requireWrite("نوشتن فایل محلی «$path»")
            val pending = PendingAction(
                type = ActionType.WORKSPACE_WRITE_FILE,
                titleFa = ActionType.WORKSPACE_WRITE_FILE.titleFa,
                summaryFa = "ذخیره فایل «$path» در فضای کاری محلی",
                previewCode = content,
                params = mapOf("path" to path.trim(), "content" to content),
            )
            _uiState.update {
                it.copy(
                    pendingActions = it.pendingActions + pending,
                    activeTab = AppDestination.CHAT,
                    snackbarMessage = "نوشتن فایل به صف تأیید اضافه شد.",
                )
            }
        } catch (e: AgentPermissionException) {
            _uiState.update { it.copy(snackbarMessage = e.message) }
            appendErrorMessage(e.message ?: "نوشتن فایل در حالت Plan مسدود شد.")
        }
    }

    fun refreshWorkspaceFiles() {
        viewModelScope.launch {
            val files = workspace.listFiles()
            _uiState.update { it.copy(workspaceFiles = files) }
        }
    }

    fun clearAllKeys() {
        viewModelScope.launch {
            prefsRepo.clearAllKeys()
            _uiState.update {
                it.copy(
                    openCodeKeyInput = "",
                    geminiKeyInput = "",
                    gitHubTokenInput = "",
                    openCodeConnected = false,
                    geminiConnected = false,
                    gitHubConnected = false,
                    repos = emptyList(),
                    connectedRepo = null,
                    snackbarMessage = "تمام کلیدهای ذخیره‌شده پاک شدند.",
                )
            }
        }
    }

    private fun appendErrorMessage(message: String) {
        appendMessageToActiveSession(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                role = MessageRole.ASSISTANT.apiValue,
                content = message,
                timestamp = SessionRepository.currentTimeShort(),
                isError = true,
            ),
        )
    }

    private fun appendMessageToActiveSession(
        message: ChatMessage,
        updateTitleFromFirst: Boolean = false,
    ) {
        _uiState.update { state ->
            val updated = state.sessions.map { session ->
                if (session.session_id == state.activeSessionId) {
                    val newTitle = if (updateTitleFromFirst && session.messages.isEmpty()) {
                        message.content.take(28).let { if (message.content.length > 28) "$it..." else it }
                    } else {
                        session.title
                    }
                    session.copy(
                        title = newTitle,
                        messages = session.messages + message,
                    )
                } else {
                    session
                }
            }
            viewModelScope.launch { sessionRepo.saveSessions(updated) }
            state.copy(sessions = updated)
        }
    }
}
