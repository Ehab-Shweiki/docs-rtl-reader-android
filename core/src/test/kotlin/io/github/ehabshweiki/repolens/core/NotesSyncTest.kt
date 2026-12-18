package io.github.ehabshweiki.repolens.core

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.UUID

/** الملاحظات عبر GitHub (P4.52): التشفير، والدمج، والمزامنة بين جهازين، والمشاركة برابط. */
class NotesSyncTest {
    private lateinit var fake: FakeGitHub

    // رموز وهمية تُبنى عند التشغيل: لا رمز في المستودع أبداً
    private val token = "ghp_" + UUID.randomUUID().toString().replace("-", "")
    private val other = "ghp_" + UUID.randomUUID().toString().replace("-", "")

    @Before
    fun setUp() {
        fake = FakeGitHub()
        fake.users[token] = FakeGitHub.User("ana", "Ana")
        fake.users[other] = FakeGitHub.User("bob", "Bob")
        UrlConnectionTransport.fallback = TestJdkTransport()
    }

    @After
    fun tearDown() {
        fake.close()
        UrlConnectionTransport.fallback = null
    }

    private fun api(t: String = token) = GitHubApi(t, fake.endpoints())

    private var clock = 1_000_000L
    private fun sync(t: String = token) = NotesSync(api(t)) { clock }

    private val key = "github.com/acme/docs"

    private fun note(id: String, repoId: String, body: String, at: Long) = Note(
        id = id, repoId = repoId, path = "README.md", commit = "a".repeat(40), line = 3, lineEnd = 3,
        phrase = "عبارة", context = "سطر فيه عبارة", body = body, createdAt = at, createdOn = "a".repeat(40),
    )

    private inline fun <reified E : Throwable> failure(block: () -> Unit): E = try {
        block()
        fail("expected ${E::class.simpleName}")
        throw AssertionError()
    } catch (e: Throwable) {
        if (e !is E) throw e
        e
    }

    @Test
    fun sealedNotesOpenOnlyWithTheirKeyAndName() {
        val k = NotesCrypto.newKey()
        val text = "ملاحظة سرّية".toByteArray()
        val sealed = NotesCrypto.seal(k, "notes-1.enc", text)
        assertTrue(sealed.startsWith("rl1:"))
        assertFalse("the body is not readable in the gist", String(java.util.Base64.getDecoder().decode(sealed.removePrefix("rl1:"))).contains("سرّية"))
        assertArrayEquals(text, NotesCrypto.open(k, "notes-1.enc", sealed))
        assertNotEquals("a fresh iv each time", sealed, NotesCrypto.seal(k, "notes-1.enc", text))
        assertTrue(failure<NotesCryptoException> { NotesCrypto.open(NotesCrypto.newKey(), "notes-1.enc", sealed) }.wrongKey)
        assertTrue("moved to another file", failure<NotesCryptoException> { NotesCrypto.open(k, "notes-2.enc", sealed) }.wrongKey)
        assertFalse(failure<NotesCryptoException> { NotesCrypto.open(k, "x", "plain text") }.wrongKey)

        val salt = NotesCrypto.randomBytes(16)
        assertArrayEquals(NotesCrypto.derive("عبارة مرور طويلة", salt, 1000), NotesCrypto.derive("عبارة مرور طويلة", salt, 1000))
        assertFalse(NotesCrypto.derive("عبارة مرور طويلة", salt, 1000).contentEquals(NotesCrypto.derive("عبارة أخرى", salt, 1000)))
        assertEquals(k.toList(), NotesCrypto.keyOf(NotesCrypto.keyText(k))!!.toList())
        assertNull(NotesCrypto.keyOf("short"))
    }

    @Test
    fun theNewerNoteWinsAndAConcurrentEditStaysInItsHistory() {
        val base = note("n1", "r", "أولى", 100)
        val a = base.edited("من الهاتف", base.parts, 200, null)
        val b = base.edited("من الحاسوب", base.parts, 300, null)
        val merged = NotesMerge.pick(a, b)
        assertEquals("من الحاسوب", merged.body)
        assertEquals(listOf("أولى", "من الهاتف"), merged.history.map { it.body })
        assertEquals(merged, NotesMerge.pick(b, a))
        // نسخة سابقة من الملاحظة نفسها لا تضيف شيئاً
        assertEquals(b, NotesMerge.pick(b, base))

        val deleted = mapOf("n1" to 250L)
        assertEquals("edited after it was deleted elsewhere: kept", listOf("n1"), NotesMerge.merge(listOf(b), emptyList(), deleted).map { it.id })
        assertTrue(NotesMerge.merge(listOf(a), emptyList(), deleted).isEmpty())

        // ما تغيّر محلياً أثناء المزامنة يُقدَّم على نتيجتها
        val snapshot = listOf(base, note("n2", "r", "ثانية", 100))
        val current = listOf(a, note("n3", "r", "جديدة", 400))
        val result = NotesMerge.rebase(snapshot, current, listOf(b, note("n2", "r", "ثانية", 100), note("n4", "r", "وصلت", 150)))
        assertEquals(listOf("n1" to "من الهاتف", "n4" to "وصلت", "n3" to "جديدة"), result.map { it.id to it.body })
    }

    @Test
    fun twoDevicesSyncThroughOneEncryptedSecretGist() {
        // الجهاز الأول ينشئ gist المزامنة
        val first = sync().connect("عبارة مرور طويلة", iterations = 1000)
        assertTrue(first.created)
        val g = fake.gists.getValue(first.gistId)
        assertFalse("secret", g.public)
        assertEquals(setOf(NotesSync.MARKER, NotesSync.README), g.files.keys)

        val a = listOf(NotesRepo("A1", key), NotesRepo("A2", "github.com/acme/other"))
        var aNotes = listOf(note("n1", "A1", "ملاحظة الهاتف", 100), note("x1", "A2", "مستودع آخر", 100), note("o1", "~opened", "ملف مفتوح", 100))
        var aState = NotesSyncState(accountId = "acc", gistId = first.gistId)
        var r = sync().sync(first.gistId, first.key, a, aNotes, aState)
        aNotes = r.notes
        aState = r.state
        assertEquals(2, r.sent)
        val file = NotesSync.fileFor(key)
        assertTrue(file in g.files.keys)
        assertFalse("the repository name is not in the gist", g.files.keys.any { "acme" in it })
        assertFalse("ciphertext only", g.files.values.any { "ملاحظة الهاتف" in it || "ملف مفتوح" in it })

        // الجهاز الثاني: عبارة خطأ لا تفتحه، والصحيحة تفتح الـ gist نفسه
        assertTrue(failure<NotesCryptoException> { sync().connect("عبارة خطأ", iterations = 1000) }.wrongKey)
        val second = sync().connect("عبارة مرور طويلة")
        assertFalse(second.created)
        assertEquals(first.gistId, second.gistId)
        val b = listOf(NotesRepo("B7", key))
        r = sync().sync(second.gistId, second.key, b, emptyList(), NotesSyncState(gistId = second.gistId))
        assertEquals("only the repository it has", listOf("n1" to "B7"), r.notes.map { it.id to it.repoId })
        assertEquals(1, r.received)
        assertEquals(0, r.sent)
        var bNotes = r.notes
        var bState = r.state

        // تعديل وإضافة في الثاني يصلان إلى الأول
        clock += 1000
        bNotes = listOf(bNotes[0].edited("عدّلها الحاسوب", bNotes[0].parts, 500, null), note("n2", "B7", "من الحاسوب", 600))
        r = sync().sync(second.gistId, second.key, b, bNotes, bState)
        bNotes = r.notes
        bState = r.state
        assertEquals(1, r.sent)
        assertTrue("the other repository's notes stay in the gist", NotesSync.fileFor("github.com/acme/other") in g.files.keys)
        r = sync().sync(first.gistId, first.key, a, aNotes, aState)
        aNotes = r.notes
        aState = r.state
        assertEquals(listOf("n1" to "عدّلها الحاسوب", "x1" to "مستودع آخر", "o1" to "ملف مفتوح", "n2" to "من الحاسوب"), aNotes.map { it.id to it.body })
        assertEquals(listOf("ملاحظة الهاتف"), aNotes[0].history.map { it.body })
        assertEquals("A1", aNotes.last().repoId)

        // حذف في الأول يصل إلى الثاني، ولا يعود
        clock += 1000
        aNotes = aNotes.filterNot { it.id == "n2" }
        aState = aState.deleted("n2", 700)
        aState = sync().sync(first.gistId, first.key, a, aNotes, aState).state
        r = sync().sync(second.gistId, second.key, b, bNotes, bState)
        assertEquals(listOf("n1"), r.notes.map { it.id })
        assertEquals(700L, r.state.deleted["n2"])

        // لا تغيير: لا يُكتب شيء
        val before = fake.requests.count { it.method == "PATCH" }
        sync().sync(second.gistId, second.key, b, r.notes, r.state)
        assertEquals(before, fake.requests.count { it.method == "PATCH" })
    }

    @Test
    fun aRepositorysNotesAreSharedByLinkAndReadByOthersWithoutAnAccount() {
        val notes = listOf(note("n1", "A1", "للمراجعين", 100))
        val sharing = NotesSharing(api()) { clock }
        val share = sharing.share(NotesSharing.bundleOf(key, notes, "ana", "Ana", clock))
        assertFalse(fake.gists.getValue(share.gistId).public)
        assertTrue(share.link.contains("#notes-key="))
        assertFalse("the key is not in the gist", fake.gists.getValue(share.gistId).files.values.any { share.key in it || "للمراجعين" in it })

        // من معه الرابط يقرؤها بلا حساب؛ الرابط قد يحيط به كلام
        val link = NotesLinks.parse("ملاحظاتي: ${share.link} .", clock)!!
        assertEquals(share.gistId, link.gistId)
        val anonymous = NotesSharing(GitHubApi("", fake.endpoints()))
        val read = anonymous.read(link)
        assertNull(fake.requests.last().authorization)
        assertEquals("ana", read.author)
        val shown = SharedNotesView.forRepo(listOf(SharedNotes(link.gistId, read, clock)), listOf(link), "R9", key, own = emptySet())
        assertEquals(listOf("${share.gistId}_n1" to "Ana"), shown.map { it.id to it.author })
        assertTrue(shown.single().readOnly)
        assertEquals("R9", shown.single().repoId)
        assertTrue("another repository", SharedNotesView.forRepo(listOf(SharedNotes(link.gistId, read, clock)), listOf(link), "R9", "github.com/acme/x", emptySet()).isEmpty())
        assertTrue("hidden", SharedNotesView.forRepo(listOf(SharedNotes(link.gistId, read, clock)), listOf(link.copy(hidden = true)), "R9", key, emptySet()).isEmpty())
        assertTrue("the owner's own notes are not repeated", SharedNotesView.forRepo(listOf(SharedNotes(link.gistId, read, clock)), listOf(link), "A1", key, setOf("n1")).isEmpty())

        // تحديث المشاركة: ما لم يتغيّر لا يُرفع
        val first = sharing.push(share, NotesSharing.bundleOf(key, notes, "ana", "Ana", clock), null)
        val patches = fake.requests.count { it.method == "PATCH" }
        assertEquals(first, sharing.push(share, NotesSharing.bundleOf(key, notes, "ana", "Ana", clock + 5), first))
        assertEquals(patches, fake.requests.count { it.method == "PATCH" })
        sharing.push(share, NotesSharing.bundleOf(key, notes + note("n2", "A1", "ثانية", 200), "ana", "Ana", clock), first)
        assertEquals(2, anonymous.read(link).notes.size)

        // إيقاف المشاركة يبطل الرابط
        sharing.stop(share)
        assertNull(fake.gists[share.gistId])
        assertEquals(GitHubErrorKind.NOT_FOUND, failure<GitHubException> { anonymous.read(link) }.kind)
        assertNull("a deleted gist ends the share", sharing.push(share, NotesSharing.bundleOf(key, notes, "ana", "Ana", clock), "old"))
        // رابط بلا مفتاحه الصحيح لا يفتحها
        val again = sharing.share(NotesSharing.bundleOf(key, notes, "ana", "Ana", clock))
        val wrong = NotesLinks.parse(NotesLinks.link(again.url, NotesCrypto.keyText(NotesCrypto.newKey())), clock)!!
        assertTrue(failure<NotesCryptoException> { anonymous.read(wrong) }.wrongKey)
    }

    @Test
    fun withoutTheGistsPermissionGitHubSaysWhichPermissionIsMissing() {
        fake.missing[token] = setOf("gists")
        val e = failure<GitHubException> { sync().connect("عبارة مرور طويلة", iterations = 1000) }
        assertEquals(GitHubErrorKind.FORBIDDEN, e.kind)
        assertEquals("gists=write", e.requiredPermission)
    }

    @Test
    fun linksAndSharesTravelWithTheSyncButNotToOthers() {
        val c = sync().connect("عبارة مرور طويلة", iterations = 1000)
        val link = NotesLinks.parse("https://gist.github.com/bob/0123456789abcdef0123#notes-key=" + NotesCrypto.keyText(NotesCrypto.newKey()), clock)!!
        val share = NotesShare("fedcba9876543210fedc", key, "https://gist.github.com/fedcba9876543210fedc", NotesCrypto.keyText(NotesCrypto.newKey()), clock)
        sync().sync(c.gistId, c.key, emptyList(), emptyList(), NotesSyncState(gistId = c.gistId, links = listOf(link), shares = listOf(share)))
        assertTrue(NotesSync.LINKS in fake.gists.getValue(c.gistId).files.keys)
        assertFalse(fake.gists.getValue(c.gistId).files.getValue(NotesSync.LINKS).contains(link.key))

        // جهاز آخر يأخذهما، وإزالة الرابط فيه تصل إلى الأول
        val r = sync().sync(c.gistId, c.key, emptyList(), emptyList(), NotesSyncState(gistId = c.gistId))
        assertEquals(listOf(link.gistId), r.state.activeLinks().map { it.gistId })
        assertEquals(key, r.state.activeShares().single().repo)
        clock += 10
        val removed = r.state.copy(links = r.state.links.map { it.copy(removed = true, at = clock) })
        sync().sync(c.gistId, c.key, emptyList(), emptyList(), removed)
        val back = sync().sync(c.gistId, c.key, emptyList(), emptyList(), NotesSyncState(gistId = c.gistId, links = listOf(link)))
        assertTrue(back.state.activeLinks().isEmpty())
    }

    @Test
    fun whatChangedDuringASyncIsKeptAndAShareIsPushedOnlyByItsOwner() {
        val l1 = NotesLink("g1", "https://gist.github.com/g1", "k", at = 1)
        val l2 = NotesLink("g2", "https://gist.github.com/g2", "k", at = 2)
        // نتيجة مزامنة حُسبت على حال سابقة، وفي هذه الأثناء أُزيل رابط وحُذفت ملاحظة على هذا الجهاز
        val result = NotesSyncState(gistId = "g", lastSync = 9, deleted = mapOf("a" to 1L, "b" to 3L), links = listOf(l1, l2))
        val now = NotesSyncState(accountId = "acc1", lastError = "x", deleted = mapOf("a" to 1L, "c" to 4L), links = listOf(l1.copy(removed = true, at = 5)))
        val after = now.after(result)
        assertEquals("g", after.gistId)
        assertEquals(9L, after.lastSync)
        assertNull(after.lastError)
        assertEquals("acc1", after.accountId)
        assertEquals(setOf("a", "b", "c"), after.deleted.keys)
        assertEquals(listOf("g2"), after.activeLinks().map { it.gistId })
        assertTrue(after.links.single { it.gistId == "g1" }.removed)

        // المشاركة تُحدَّث بحساب صاحبها على الموقع نفسه وحده، لا بحساب آخر ولا بالاسم نفسه على موقع آخر
        val acc = HostAccount.gitHub("acc1", Account("ana"), fake.endpoints(), 0)
        val share = NotesShare("g3", key, "https://gist.github.com/g3", "k", 1, owner = "Ana", api = acc.apiBase)
        assertTrue(share.ownedBy(acc))
        assertFalse(share.ownedBy(acc.copy(login = "bob")))
        assertFalse(share.ownedBy(acc.copy(apiBase = "https://api.github.com")))
    }

    @Test
    fun linksAreReadFromThePastedTextAndTheirServerIsKnown() {
        val k = NotesCrypto.keyText(NotesCrypto.newKey())
        val l = NotesLinks.parse("https://gist.github.com/ana/abcdef0123456789abcd#notes-key=$k", 1)!!
        assertEquals("abcdef0123456789abcd", l.gistId)
        assertEquals("https://gist.github.com/ana/abcdef0123456789abcd", l.url)
        assertEquals("https://api.github.com", NotesLinks.apiBase(l.url, emptyList()))
        assertNotNull(NotesLinks.parse("https://gist.github.com/abcdef0123456789abcd#x=1&notes-key=$k", 1))
        assertNull("no key", NotesLinks.parse("https://gist.github.com/ana/abcdef0123456789abcd", 1))
        assertNull("a short key", NotesLinks.parse("https://gist.github.com/ana/abcdef0123456789abcd#notes-key=abc", 1))
        assertEquals("https://ghe.example.com/api/v3", NotesLinks.apiBase("https://ghe.example.com/gist/ana/abcdef0123456789", emptyList()))
        assertNull("plain http without an account", NotesLinks.apiBase("http://example.com/gist/abcdef0123456789", emptyList()))
        val acc = HostAccount.gitHub("acc1", Account("ana"), fake.endpoints(), 0)
        val local = "http://127.0.0.1:${fake.port}/gist/abcdef0123456789"
        assertEquals(fake.endpoints().apiBase, NotesLinks.apiBase(local, listOf(acc)))
        assertEquals("acc1", NotesLinks.accountFor(local, listOf(acc))?.id)
    }
}
