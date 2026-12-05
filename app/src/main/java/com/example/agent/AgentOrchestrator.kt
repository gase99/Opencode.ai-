package com.example.agent

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

data class ParsedToolIntent(
    val tool: String,
    val params: Map<String, String>,
)

/**
 * هماهنگ‌کننده پرامپت سیستمی عامل و استخراج پیشنهاد ابزارها از پاسخ مدل.
 */
object AgentOrchestrator {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java),
    )

    private val actionBlockRegex = Regex("```agent_action\\s*\\n([\\s\\S]*?)\\n```")

    fun buildSystemPrompt(
        mode: AgentMode,
        connectedRepo: GitHubRepo?,
    ): String = buildString {
        appendLine("تو یک دستیار مهندسی نرم‌افزار فارسی‌زبان و حرفه‌ای هستی.")
        appendLine("همیشه به زبان فارسی روان و دقیق پاسخ بده و بلوک‌های کد را با Markdown استاندارد بنویس.")
        appendLine("حالت فعلی عامل: ${mode.titleFa}.")
        if (mode == AgentMode.PLAN) {
            appendLine("محدودیت حیاتی حالت Plan: تو فقط دسترسی خواندن و تحلیل داری. اگر کاربر خواست فایلی بنویسد، PR بسازد، یا دستور Shell اجرا کند، باید توضیح بدهی که در حالت Plan امکان تغییر وجود ندارد (یا اگر بلوک ابزار پیشنهادی بنویسی، سیستم آن را با خطای مجوز مسدود می‌کند).")
        } else {
            appendLine("در حالت Build: می‌توانی علاوه بر خواندن، پیشنهاد تغییر فایل، ایجاد شاخه و Pull Request در GitHub، ایجاد Issue، نوشتن فایل محلی یا اجرای دستور Shell بدهی. هر عملیات تغییر یا اجرا قبل از اعمال در صف تأیید کاربر قرار می‌گیرد.")
        }
        if (connectedRepo != null) {
            appendLine("مخزن GitHub متصل فعلی: ${connectedRepo.fullName} (شاخه پیش‌فرض: ${connectedRepo.defaultBranch}).")
        } else {
            appendLine("در حال حاضر هیچ مخزن GitHub متصل نیست.")
        }
        appendLine()
        appendLine("در صورت نیاز به اجرای یک ابزار، دقیقاً یک بلوک JSON با فرمت زیر در انتهای پاسخ قرار بده:")
        appendLine("```agent_action")
        appendLine("""{"tool": "<tool_name>", "params": { ... }}""")
        appendLine("```")
        appendLine("ابزارهای خواندنی مجاز در هر دو حالت:")
        appendLine("- github_read_file: {\"owner\", \"repo\", \"path\", \"ref\"}")
        appendLine("- github_list_issues: {\"owner\", \"repo\"}")
        appendLine("- github_list_prs: {\"owner\", \"repo\"}")
        appendLine("- workspace_read_file: {\"path\"}")
        appendLine("ابزارهای تغییردهنده (فقط در حالت Build و پس از تأیید کاربر):")
        appendLine("- github_write_file: {\"owner\", \"repo\", \"branch\", \"base_branch\", \"path\", \"content\", \"message\"}")
        appendLine("- github_create_pr: {\"owner\", \"repo\", \"title\", \"body\", \"head\", \"base\"}")
        appendLine("- github_create_issue: {\"owner\", \"repo\", \"title\", \"body\"}")
        appendLine("- workspace_write_file: {\"path\", \"content\"}")
        appendLine("- shell_execute: {\"command\"}")
    }

    fun parseToolIntents(responseText: String): List<ParsedToolIntent> {
        return actionBlockRegex.findAll(responseText).mapNotNull { match ->
            val rawJson = match.groupValues[1].trim()
            try {
                val parsed = mapAdapter.fromJson(rawJson) ?: return@mapNotNull null
                val tool = (parsed["tool"] as? String)?.trim().orEmpty()
                if (tool.isEmpty()) return@mapNotNull null
                val rawParams = parsed["params"] as? Map<*, *> ?: emptyMap<Any?, Any?>()
                val stringParams = rawParams.entries
                    .mapNotNull { (k, v) ->
                        val key = k?.toString()?.trim() ?: return@mapNotNull null
                        val value = v?.toString() ?: ""
                        key to value
                    }
                    .toMap()
                ParsedToolIntent(tool = tool, params = stringParams)
            } catch (_: Exception) {
                null
            }
        }.toList()
    }

    fun stripToolBlocks(responseText: String): String =
        actionBlockRegex.replace(responseText, "").trim()

    fun isReadOnlyTool(toolName: String): Boolean = toolName in setOf(
        "github_read_file",
        "github_list_contents",
        "github_list_issues",
        "github_list_prs",
        "workspace_read_file",
        "workspace_list",
    )

    fun toPendingAction(
        intent: ParsedToolIntent,
        connectedRepo: GitHubRepo?,
    ): PendingAction? {
        val owner = intent.params["owner"]?.takeIf { it.isNotBlank() } ?: connectedRepo?.owner.orEmpty()
        val repo = intent.params["repo"]?.takeIf { it.isNotBlank() } ?: connectedRepo?.name.orEmpty()
        val params = intent.params.toMutableMap().apply {
            if (owner.isNotBlank()) put("owner", owner)
            if (repo.isNotBlank()) put("repo", repo)
        }

        return when (intent.tool) {
            "github_create_branch" -> {
                val newBranch = params["new_branch"] ?: params["branch"] ?: "agent/update"
                val baseBranch = params["base_branch"] ?: connectedRepo?.defaultBranch ?: "main"
                PendingAction(
                    type = ActionType.GITHUB_CREATE_BRANCH,
                    titleFa = ActionType.GITHUB_CREATE_BRANCH.titleFa,
                    summaryFa = "ساخت شاخه «$newBranch» از «$baseBranch» در مخزن $owner/$repo",
                    params = params + mapOf("new_branch" to newBranch, "base_branch" to baseBranch),
                )
            }
            "github_write_file" -> {
                val path = params["path"].orEmpty()
                val branch = params["branch"] ?: "agent/patch"
                val content = params["content"].orEmpty()
                PendingAction(
                    type = ActionType.GITHUB_WRITE_FILE,
                    titleFa = ActionType.GITHUB_WRITE_FILE.titleFa,
                    summaryFa = "ذخیره فایل «$path» در شاخه «$branch» مخزن $owner/$repo",
                    previewCode = content,
                    params = params + mapOf("branch" to branch),
                )
            }
            "github_create_pr" -> {
                val title = params["title"] ?: "پیشنهاد تغییر توسط ایجنت"
                val head = params["head"].orEmpty()
                val base = params["base"] ?: connectedRepo?.defaultBranch ?: "main"
                PendingAction(
                    type = ActionType.GITHUB_CREATE_PR,
                    titleFa = ActionType.GITHUB_CREATE_PR.titleFa,
                    summaryFa = "ارسال PR «$title» از شاخه «$head» به «$base» در $owner/$repo",
                    previewCode = params["body"],
                    params = params + mapOf("title" to title, "base" to base),
                )
            }
            "github_create_issue" -> {
                val title = params["title"] ?: "گزارش جدید"
                PendingAction(
                    type = ActionType.GITHUB_CREATE_ISSUE,
                    titleFa = ActionType.GITHUB_CREATE_ISSUE.titleFa,
                    summaryFa = "ایجاد Issue با عنوان «$title» در $owner/$repo",
                    previewCode = params["body"],
                    params = params,
                )
            }
            "github_update_issue" -> {
                val number = params["issue_number"].orEmpty()
                PendingAction(
                    type = ActionType.GITHUB_UPDATE_ISSUE,
                    titleFa = ActionType.GITHUB_UPDATE_ISSUE.titleFa,
                    summaryFa = "به‌روزرسانی Issue #$number در $owner/$repo",
                    previewCode = params["body"],
                    params = params,
                )
            }
            "workspace_write_file" -> {
                val path = params["path"] ?: "note.txt"
                val content = params["content"].orEmpty()
                PendingAction(
                    type = ActionType.WORKSPACE_WRITE_FILE,
                    titleFa = ActionType.WORKSPACE_WRITE_FILE.titleFa,
                    summaryFa = "نوشتن فایل محلی «$path» در فضای کاری ایزوله",
                    previewCode = content,
                    params = params + mapOf("path" to path),
                )
            }
            "shell_execute" -> {
                val cmd = params["command"].orEmpty()
                PendingAction(
                    type = ActionType.SHELL_EXECUTE,
                    titleFa = ActionType.SHELL_EXECUTE.titleFa,
                    summaryFa = "اجرای دستور Shell در فضای کاری Build",
                    previewCode = cmd,
                    params = params,
                )
            }
            else -> null
        }
    }
}
