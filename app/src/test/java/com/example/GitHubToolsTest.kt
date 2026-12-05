package com.example

import com.example.agent.AccessController
import com.example.agent.AgentMode
import com.example.agent.GitHubTools
import com.example.utils.AgentApiException
import com.example.utils.AgentPermissionException
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GitHubToolsTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `listRepos parses user repositories`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    [
                      {
                        "id": 101,
                        "name": "sample-repo",
                        "full_name": "octocat/sample-repo",
                        "owner": {"login": "octocat"},
                        "description": "Test repo",
                        "default_branch": "main",
                        "private": false,
                        "stargazers_count": 42,
                        "language": "Kotlin",
                        "html_url": "https://github.com/octocat/sample-repo"
                      }
                    ]
                    """.trimIndent(),
                ),
        )

        val gh = GitHubTools("ghp_testtoken_12345678", server.url("/").toString())
        val repos = gh.listRepos()
        assertEquals(1, repos.size)
        assertEquals("octocat/sample-repo", repos[0].fullName)
        assertEquals("main", repos[0].defaultBranch)
    }

    @Test
    fun `getFileContent decodes base64 content`() = runTest {
        val encoded = "Hello Persian Agent!".encodeUtf8().base64()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"name":"README.md","path":"README.md","sha":"abc123","content":"$encoded"}"""),
        )

        val gh = GitHubTools("ghp_testtoken_12345678", server.url("/").toString())
        val file = gh.getFileContent("octocat", "sample-repo", "README.md")
        assertEquals("Hello Persian Agent!", file.decodedContent)
        assertEquals("abc123", file.sha)
    }

    @Test
    fun `create file on new branch and open pull request in Build mode`() = runTest {
        // 1. get base ref SHA
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"object":{"sha":"base_sha_111"}}"""))
        // 2. create branch ref
        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"ref":"refs/heads/feat/agent"}"""))
        // 3. check existing file -> 404
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
        // 4. create file PUT
        server.enqueue(MockResponse().setResponseCode(201).setBody("""{"commit":{"sha":"commit_sha_999"}}"""))
        // 5. create PR POST
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    """
                    {
                      "number": 7,
                      "title": "Add test file",
                      "body": "PR body",
                      "state": "open",
                      "head": {"ref": "feat/agent"},
                      "base": {"ref": "main"},
                      "user": {"login": "octocat"},
                      "html_url": "https://github.com/octocat/sample-repo/pull/7"
                    }
                    """.trimIndent(),
                ),
        )

        val gh = GitHubTools("ghp_testtoken_12345678", server.url("/").toString())
        val buildAccess = AccessController(AgentMode.BUILD)

        val branch = gh.createBranch("octocat", "sample-repo", "feat/agent", "main", buildAccess)
        assertEquals("feat/agent", branch)

        val commitSha = gh.createOrUpdateFile(
            owner = "octocat",
            repo = "sample-repo",
            path = "docs/test.md",
            content = "# Hello",
            commitMessage = "Add test",
            branch = "feat/agent",
            accessController = buildAccess,
        )
        assertEquals("commit_sha_999", commitSha)

        val pr = gh.createPullRequest(
            owner = "octocat",
            repo = "sample-repo",
            title = "Add test file",
            body = "PR body",
            head = "feat/agent",
            base = "main",
            accessController = buildAccess,
        )
        assertEquals(7, pr.number)
        assertEquals("feat/agent", pr.headRef)
    }

    @Test(expected = AgentPermissionException::class)
    fun `write in Plan mode is blocked before any HTTP call`() = runTest {
        val gh = GitHubTools("ghp_testtoken_12345678", server.url("/").toString())
        val planAccess = AccessController(AgentMode.PLAN)
        gh.createIssue("octocat", "sample-repo", "Test", "Body", planAccess)
    }

    @Test
    fun `404 maps to clear Persian error`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"message":"Not Found"}"""))
        val gh = GitHubTools("ghp_testtoken_12345678", server.url("/").toString())
        var err: AgentApiException? = null
        try {
            gh.getFileContent("octocat", "missing-repo", "nofile.txt")
        } catch (e: AgentApiException) {
            err = e
        }
        assertEquals(404, err?.httpCode)
        assertTrue(err?.message?.contains("یافت نشد") == true)
    }
}
