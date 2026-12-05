package com.example

import com.example.agent.AccessController
import com.example.agent.AgentMode
import com.example.agent.AgentOrchestrator
import com.example.agent.SessionRepository
import com.example.agent.WorkspaceSandbox
import com.example.utils.AgentPermissionException
import com.example.utils.SecureLogger
import com.example.utils.Validators
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModesAndSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `AccessController blocks write and shell in Plan mode with Persian message`() {
        val plan = AccessController(AgentMode.PLAN)
        assertTrue(plan.canRead())
        assertFalse(plan.canWrite())
        assertFalse(plan.canExecuteShell())

        var writeBlockedMsg = ""
        try {
            plan.requireWrite("ایجاد فایل")
        } catch (e: AgentPermissionException) {
            writeBlockedMsg = e.message.orEmpty()
        }
        assertTrue(writeBlockedMsg.contains("Plan"))
        assertTrue(writeBlockedMsg.contains("مسدود"))

        var shellBlockedMsg = ""
        try {
            plan.requireExecuteShell("echo test")
        } catch (e: AgentPermissionException) {
            shellBlockedMsg = e.message.orEmpty()
        }
        assertTrue(shellBlockedMsg.contains("Plan"))
    }

    @Test
    fun `WorkspaceSandbox executes write and shell echo test in Build mode`() = runTest {
        val sandbox = WorkspaceSandbox(tempFolder.newFolder("ws"))
        val build = AccessController(AgentMode.BUILD)

        val writeMsg = sandbox.writeFile("hello.txt", "سلام دنیا", build)
        assertTrue(writeMsg.contains("hello.txt"))
        assertEquals("سلام دنیا", sandbox.readFile("hello.txt"))

        val shellOut = sandbox.executeShell("echo test", build)
        assertTrue(shellOut.contains("کد خروج: 0"))
        assertTrue(shellOut.contains("test"))
    }

    @Test
    fun `SecureLogger masks keys showing only first 4 and last 4 chars`() {
        val masked = SecureLogger.maskSecret("oc_sk_1234567890abcd")
        assertEquals("oc_s****abcd", masked)

        val sanitized = SecureLogger.sanitize("Authorization: Bearer oc_sk_abcdef1234567890")
        assertFalse(sanitized.contains("abcdef1234567890"))
        assertTrue(sanitized.contains("oc_s****7890"))
    }

    @Test
    fun `Validators enforce oc_sk_ prefix on OpenCode keys`() {
        assertFalse(Validators.validateOpenCodeKey("invalid_key_123").isValid)
        assertTrue(Validators.validateOpenCodeKey("oc_sk_valid_key_1234").isValid)
    }

    @Test
    fun `SessionRepository persists and reloads JSON sessions`() = runTest {
        val jsonFile = tempFolder.newFile("sessions.json")
        val repo = SessionRepository(jsonFile)
        val s1 = repo.createNewSession(mode = AgentMode.BUILD, modelId = "gpt-6.2-astra")
        repo.saveSessions(listOf(s1))

        val loaded = repo.loadSessions()
        assertEquals(1, loaded.size)
        assertEquals(s1.session_id, loaded[0].session_id)
        assertEquals("build", loaded[0].mode)
        assertEquals("gpt-6.2-astra", loaded[0].model)
    }

    @Test
    fun `AgentOrchestrator parses agent_action blocks cleanly`() {
        val sample = """
            این دستور را اجرا می‌کنم:
            ```agent_action
            {"tool": "shell_execute", "params": {"command": "echo test"}}
            ```
        """.trimIndent()
        val intents = AgentOrchestrator.parseToolIntents(sample)
        assertEquals(1, intents.size)
        assertEquals("shell_execute", intents[0].tool)
        assertEquals("echo test", intents[0].params["command"])
    }
}
