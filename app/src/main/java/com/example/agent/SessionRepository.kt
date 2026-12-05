package com.example.agent

import android.content.Context
import com.example.utils.SecureLogger
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/**
 * مدیریت نشست‌ها و ذخیره تاریخچه مکالمات در فایل JSON محلی (sessions.json).
 */
class SessionRepository(
    private val storageFile: File,
) {
    constructor(context: Context) : this(File(context.filesDir, "sessions.json"))

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val listAdapter = moshi.adapter<List<AgentSession>>(
        Types.newParameterizedType(List::class.java, AgentSession::class.java),
    )

    suspend fun loadSessions(): List<AgentSession> = withContext(Dispatchers.IO) {
        if (!storageFile.exists()) return@withContext emptyList()
        return@withContext try {
            val raw = storageFile.readText()
            if (raw.isBlank()) emptyList() else listAdapter.fromJson(raw).orEmpty()
        } catch (e: Exception) {
            SecureLogger.error("SessionRepo", "خطا در خواندن تاریخچه نشست‌ها: ${e.message}")
            emptyList()
        }
    }

    suspend fun saveSessions(sessions: List<AgentSession>) = withContext(Dispatchers.IO) {
        try {
            storageFile.parentFile?.mkdirs()
            storageFile.writeText(listAdapter.toJson(sessions))
        } catch (e: Exception) {
            SecureLogger.error("SessionRepo", "خطا در ذخیره تاریخچه نشست‌ها: ${e.message}")
        }
    }

    fun createNewSession(
        mode: AgentMode = AgentMode.PLAN,
        modelId: String = "gemini-4-hydrogen",
        provider: LlmProvider = LlmProvider.GEMINI,
        connectedRepo: String? = null,
        title: String = "نشست جدید",
    ): AgentSession = AgentSession(
        session_id = UUID.randomUUID().toString(),
        created_at = currentIso8601(),
        title = title,
        mode = mode.id,
        model = modelId,
        provider = provider.name,
        connected_repo = connectedRepo,
        messages = emptyList(),
    )

    companion object {
        fun currentIso8601(): String {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            return sdf.format(Date())
        }

        fun currentTimeShort(): String {
            val sdf = SimpleDateFormat("HH:mm", Locale.US)
            return sdf.format(Date())
        }
    }
}
