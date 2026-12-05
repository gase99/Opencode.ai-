package com.example.agent

import android.content.Context
import com.example.utils.AgentValidationException
import com.example.utils.SecureLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * فضای کاری ایزوله محلی برای خواندن/نوشتن فایل و اجرای امن دستورات ساده Shell در حالت Build.
 * تمام عملیات نوشتن و اجرا توسط AccessController کنترل می‌شوند.
 */
class WorkspaceSandbox(
    private val rootDir: File,
) {
    constructor(context: Context) : this(File(context.filesDir, "agent_workspace"))

    init {
        if (!rootDir.exists()) {
            rootDir.mkdirs()
        }
    }

    suspend fun listFiles(): List<WorkspaceFile> = withContext(Dispatchers.IO) {
        if (!rootDir.exists()) return@withContext emptyList()
        rootDir.walkTopDown()
            .filter { it.isFile }
            .map { file ->
                val rel = file.relativeTo(rootDir).path
                val preview = runCatching { file.readText().take(240) }.getOrDefault("")
                WorkspaceFile(name = rel, sizeBytes = file.length(), contentPreview = preview)
            }
            .toList()
            .sortedBy { it.name }
    }

    suspend fun readFile(relativePath: String): String = withContext(Dispatchers.IO) {
        val target = resolveSafeFile(relativePath)
        if (!target.exists() || !target.isFile) {
            throw AgentValidationException("فایل «$relativePath» در فضای کاری یافت نشد.")
        }
        target.readText()
    }

    suspend fun writeFile(
        relativePath: String,
        content: String,
        accessController: AccessController,
    ): String = withContext(Dispatchers.IO) {
        accessController.requireWrite("نوشتن فایل محلی «$relativePath»")
        val target = resolveSafeFile(relativePath)
        target.parentFile?.mkdirs()
        target.writeText(content)
        SecureLogger.info("WorkspaceSandbox", "فایل محلی $relativePath با موفقیت ذخیره شد.")
        "فایل «$relativePath» با حجم ${content.toByteArray().size} بایت در فضای کاری ذخیره شد."
    }

    suspend fun executeShell(
        command: String,
        accessController: AccessController,
    ): String = withContext(Dispatchers.IO) {
        accessController.requireExecuteShell(command)
        val trimmed = command.trim()
        if (trimmed.isEmpty()) {
            throw AgentValidationException("دستور Shell نمی‌تواند خالی باشد.")
        }
        SecureLogger.info("WorkspaceSandbox", "اجرای دستور در محیط ایزوله Build: $trimmed")
        val process = ProcessBuilder("sh", "-c", trimmed)
            .directory(rootDir)
            .redirectErrorStream(true)
            .start()

        val finished = process.waitFor(5, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return@withContext "زمان اجرای دستور (۵ ثانیه) به پایان رسید و فرآیند متوقف شد."
        }
        val output = process.inputStream.bufferedReader().readText().trim()
        val exitCode = process.exitValue()
        buildString {
            append("کد خروج: $exitCode")
            if (output.isNotEmpty()) {
                append("\n")
                append(output.take(4000))
            } else {
                append("\n(بدون خروجی متنی)")
            }
        }
    }

    private fun resolveSafeFile(relativePath: String): File {
        val clean = relativePath.trim().trimStart('/')
        if (clean.isEmpty() || clean.contains("..")) {
            throw AgentValidationException("مسیر فایل «$relativePath» نامعتبر است.")
        }
        val candidate = File(rootDir, clean)
        val rootCanonical = rootDir.canonicalPath
        val targetCanonical = candidate.canonicalPath
        if (targetCanonical != rootCanonical && !targetCanonical.startsWith("$rootCanonical${File.separator}")) {
            throw AgentValidationException("دسترسی به خارج از فضای کاری مجاز نیست.")
        }
        return candidate
    }
}
