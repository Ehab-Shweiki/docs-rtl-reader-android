package io.github.ehabshweiki.docsreader.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.UUID

/** عميل GitHub أمام خادم وهمي محلي: ما يُرسَل، وكيف يُفهم كل نوع من الرفض. */
class GitHubApiTest {
    private lateinit var fake: FakeGitHub

    // رمز وهمي يُبنى عند التشغيل: لا رمز في المستودع أبداً
    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")

    @Before
    fun setUp() {
        fake = FakeGitHub()
    }

    @After
    fun tearDown() = fake.close()

    private fun api(t: String = token) = GitHubApi(t, fake.endpoints())

    private fun failure(block: () -> Unit): GitHubException = try {
        block()
        fail("expected a GitHubException")
        throw AssertionError()
    } catch (e: GitHubException) {
        e
    }

    @Test
    fun userOfAFineGrainedToken() {
        fake.users[token] = FakeGitHub.User("octo", "أحمد Octo", expires = "2027-01-31 10:00:00 UTC")
        val account = api().user()
        assertEquals("octo", account.login)
        assertEquals("أحمد Octo", account.name)
        assertNull("a fine-grained token announces no scopes", account.scopes)
        assertFalse(account.lacksRepoScope)
        assertEquals(1801389600000L, account.tokenExpiresAt)

        val sent = fake.requests.single()
        assertEquals("/api/user", sent.path)
        assertEquals("Bearer $token", sent.authorization)
        assertEquals("application/vnd.github+json", sent.headers["accept"])
        assertEquals(GitHubApi.API_VERSION, sent.headers["x-github-api-version"])
        assertEquals(GitHubApi.USER_AGENT, sent.headers["user-agent"])
    }

    @Test
    fun scopesOfAClassicToken() {
        fake.users[token] = FakeGitHub.User("octo", scopes = "repo, read:org")
        val account = api().user()
        assertEquals(listOf("repo", "read:org"), account.scopes)
        assertFalse(account.lacksRepoScope)
        assertNull(account.name)
        assertNull(account.tokenExpiresAt)

        fake.users[token] = FakeGitHub.User("octo", scopes = "gist")
        assertTrue(api().user().lacksRepoScope)
    }

    @Test
    fun expiryFormats() {
        assertEquals(1801389600000L, GitHubApi.parseExpiry("2027-01-31 10:00:00 UTC"))
        assertEquals(1801389600000L, GitHubApi.parseExpiry("2027-01-31 12:00:00 +0200"))
        assertNull(GitHubApi.parseExpiry("soon"))
    }

    @Test
    fun aWrongTokenIsUnauthorizedAndNeverQuoted() {
        val e = failure { api().user() }
        assertEquals(GitHubErrorKind.UNAUTHORIZED, e.kind)
        assertEquals(401, e.status)
        assertEquals("Bad credentials", e.message)
        assertFalse(e.toString().contains(token))
    }

    @Test
    fun forbiddenCarriesThePermissionGitHubAsksFor() {
        fake.routes["GET /api/user"] = { ex ->
            ex.responseHeaders.add("X-Accepted-GitHub-Permissions", "pull_requests=write")
            ex.reply(403, """{"message":"Resource not accessible by personal access token"}""")
        }
        val e = failure { api().user() }
        assertEquals(GitHubErrorKind.FORBIDDEN, e.kind)
        assertEquals("pull_requests=write", e.requiredPermission)
        assertEquals("Resource not accessible by personal access token", e.message)
    }

    @Test
    fun rateLimits() {
        fake.routes["GET /api/user"] = { ex ->
            ex.responseHeaders.add("X-RateLimit-Remaining", "0")
            ex.responseHeaders.add("X-RateLimit-Reset", "1900000000")
            ex.reply(403, """{"message":"API rate limit exceeded"}""")
        }
        val primary = failure { api().user() }
        assertEquals(GitHubErrorKind.RATE_LIMITED, primary.kind)
        assertEquals(1900000000000L, primary.retryAt)

        fake.routes["GET /api/user"] = { ex ->
            ex.responseHeaders.add("Retry-After", "60")
            ex.reply(429, """{"message":"You have exceeded a secondary rate limit"}""")
        }
        val before = System.currentTimeMillis()
        val secondary = failure { api().user() }
        assertEquals(GitHubErrorKind.RATE_LIMITED, secondary.kind)
        assertTrue(secondary.retryAt!! >= before + 60_000)
    }

    @Test
    fun otherStatuses() {
        fake.routes["GET /api/user"] = { ex -> ex.reply(404, """{"message":"Not Found"}""") }
        assertEquals(GitHubErrorKind.NOT_FOUND, failure { api().user() }.kind)

        fake.routes["GET /api/user"] = { ex -> ex.reply(502, "<html>Bad gateway</html>", "text/html") }
        val server = failure { api().user() }
        assertEquals(GitHubErrorKind.SERVER, server.kind)
        assertEquals("HTTP 502", server.message)

        fake.routes["GET /api/user"] = { ex -> ex.reply(200, "<html>captive portal</html>", "text/html") }
        assertEquals(GitHubErrorKind.INVALID, failure { api().user() }.kind)

        fake.routes["GET /api/user"] = { ex -> ex.reply(200, """{"id":1}""") }
        assertEquals(GitHubErrorKind.INVALID, failure { api().user() }.kind)
    }

    @Test
    fun noServerIsANetworkError() {
        val endpoints = fake.endpoints()
        fake.close()
        val e = failure { GitHubApi(token, endpoints).user() }
        assertEquals(GitHubErrorKind.NETWORK, e.kind)
        assertNotNull(e.cause)
    }

    @Test
    fun aRedirectInsideTheServerIsFollowed() {
        fake.users[token] = FakeGitHub.User("octo")
        fake.routes["GET /api/user"] = { ex ->
            ex.responseHeaders.add("Location", "/api/moved/user")
            ex.reply(301, "")
        }
        fake.routes["GET /api/moved/user"] = { ex -> ex.reply(200, """{"login":"moved"}""") }
        assertEquals("moved", api().user().login)
    }

    @Test
    fun aRedirectToAnotherServerIsRefusedAndTheTokenStaysHome() {
        FakeGitHub().use { other ->
            fake.routes["GET /api/user"] = { ex ->
                ex.responseHeaders.add("Location", "http://127.0.0.1:${other.port}/api/user")
                ex.reply(302, "")
            }
            val e = failure { api().user() }
            assertEquals(GitHubErrorKind.INVALID, e.kind)
            assertTrue("the other server must not be contacted", other.requests.isEmpty())
        }
    }
}
