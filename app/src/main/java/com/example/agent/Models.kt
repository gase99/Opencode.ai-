package com.example.agent

import com.squareup.moshi.JsonClass
import java.util.UUID

enum class LlmProvider(val displayName: String) {
    OPENCODE("OpenCode"),
    GEMINI("Gemini"),
}

enum class AgentMode(val id: String, val titleFa: String, val badgeFa: String) {
    PLAN("plan", "Plan (فقط خواندن)", "فقط خواندن"),
    BUILD("build", "Build (خواندن + نوشتن + اجرا)", "خواندن، نوشتن و اجرا"),
}

enum class MessageRole(val apiValue: String) {
    USER("user"),
    ASSISTANT("assistant"),
    TOOL("tool"),
    SYSTEM("system"),
}

data class ModelInfo(
    val id: String,
    val displayName: String,
    val provider: LlmProvider,
    val contextLength: Int? = null,
    val pricingSummary: String? = null,
    val capabilities: List<String> = emptyList(),
    val descriptionFa: String = "",
)

@JsonClass(generateAdapter = true)
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: String,
    val content: String,
    val timestamp: String = "",
    val toolName: String? = null,
    val isError: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class AgentSession(
    val session_id: String,
    val created_at: String,
    val title: String,
    val mode: String,
    val model: String,
    val provider: String,
    val connected_repo: String? = null,
    val messages: List<ChatMessage> = emptyList(),
)

enum class ActionType(val titleFa: String) {
    GITHUB_CREATE_BRANCH("ایجاد شاخه جدید در GitHub"),
    GITHUB_WRITE_FILE("ایجاد یا ویرایش فایل در GitHub"),
    GITHUB_CREATE_PR("ایجاد Pull Request در GitHub"),
    GITHUB_CREATE_ISSUE("ایجاد Issue جدید در GitHub"),
    GITHUB_UPDATE_ISSUE("به‌روزرسانی Issue در GitHub"),
    WORKSPACE_WRITE_FILE("نوشتن فایل در فضای کاری محلی"),
    SHELL_EXECUTE("اجرای دستور Shell در محیط ایزوله Build"),
}

data class PendingAction(
    val id: String = UUID.randomUUID().toString(),
    val type: ActionType,
    val titleFa: String,
    val summaryFa: String,
    val previewCode: String? = null,
    val params: Map<String, String> = emptyMap(),
)

data class GitHubRepo(
    val id: Long,
    val name: String,
    val fullName: String,
    val owner: String,
    val description: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val stars: Int,
    val language: String,
    val htmlUrl: String,
)

data class GitHubContentItem(
    val name: String,
    val path: String,
    val type: String, // "file" or "dir"
    val size: Long,
    val sha: String,
)

data class GitHubFileContent(
    val name: String,
    val path: String,
    val sha: String,
    val decodedContent: String,
)

data class GitHubIssue(
    val number: Int,
    val title: String,
    val body: String,
    val state: String,
    val author: String,
    val htmlUrl: String,
    val createdAt: String,
)

data class GitHubPullRequest(
    val number: Int,
    val title: String,
    val body: String,
    val state: String,
    val headRef: String,
    val baseRef: String,
    val author: String,
    val htmlUrl: String,
)

data class WorkspaceFile(
    val name: String,
    val sizeBytes: Long,
    val contentPreview: String,
)
