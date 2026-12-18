package io.github.ehabshweiki.repolens.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ehabshweiki.repolens.core.GitHubApi
import io.github.ehabshweiki.repolens.core.GitHubEndpoints
import io.github.ehabshweiki.repolens.core.GitHubErrorKind
import io.github.ehabshweiki.repolens.core.GitHubException
import io.github.ehabshweiki.repolens.core.HostAccount
import io.github.ehabshweiki.repolens.core.HostApis
import io.github.ehabshweiki.repolens.core.JsonFile
import io.github.ehabshweiki.repolens.core.Note
import io.github.ehabshweiki.repolens.core.NotesCrypto
import io.github.ehabshweiki.repolens.core.NotesCryptoException
import io.github.ehabshweiki.repolens.core.NotesLinks
import io.github.ehabshweiki.repolens.core.NotesMerge
import io.github.ehabshweiki.repolens.core.NotesRepo
import io.github.ehabshweiki.repolens.core.NotesSharing
import io.github.ehabshweiki.repolens.core.NotesSync
import io.github.ehabshweiki.repolens.core.NotesSyncState
import io.github.ehabshweiki.repolens.core.SharedNotes
import io.github.ehabshweiki.repolens.core.SharedNotesView
import io.github.ehabshweiki.repolens.core.WebHostKind
import io.github.ehabshweiki.repolens.core.notesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File

/**
 * الملاحظات عبر GitHub على سطح المكتب (P4.52): ما في أندرويد نفسه من core ([NotesSync]، [NotesSharing])،
 * والمفتاح المشتق من عبارة المرور في ملف بـ DPAPI ([DesktopVault]) كرموز الحسابات.
 */
class DesktopNotesSync(private val model: DesktopModel) {
    private val stateFile: JsonFile<NotesSyncState> = JsonFile.syncState(File(model.base, "notes-sync.json"))
    private val sharedFile: JsonFile<List<SharedNotes>> = JsonFile.shared(File(model.base, "shared-notes.json"))
    private val vault = DesktopVault(File(model.base, "notes-sync.bin"), entropy = "io.github.ehabshweiki.repolens/notes-sync".toByteArray(Charsets.UTF_8))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val lock = Mutex()
    private var pending: Job? = null

    var state: NotesSyncState by mutableStateOf(stateFile.load())
        private set
    var shared: List<SharedNotes> by mutableStateOf(sharedFile.load())
        private set
    var busy by mutableStateOf(false)
        private set

    /** الملاحظات بعد آخر مزامنة: تغيّرها بالمزامنة نفسها لا يطلب أخرى. */
    private var atSync: List<Note>? = null

    private fun update(f: (NotesSyncState) -> NotesSyncState) {
        state = f(state)
        stateFile.save(state)
    }

    private fun updateShared(f: (List<SharedNotes>) -> List<SharedNotes>) {
        shared = f(shared)
        sharedFile.save(shared)
    }

    val gitHubAccounts: List<HostAccount> get() = model.state.accounts.filter { it.kind == WebHostKind.GITHUB && !it.signedOut }

    /** حساب الملاحظات: الذي اختاره المستخدم، وإلا أول حساب GitHub. */
    val account: HostAccount? get() = gitHubAccounts.let { all -> all.firstOrNull { it.id == state.accountId } ?: all.firstOrNull() }

    fun chooseAccount(id: String) {
        if (id == account?.id && state.accountId != null) return
        vault.clear()
        update { it.copy(accountId = id, gistId = null, lastSync = null, lastError = null) }
    }

    private val wanted: Boolean get() = state.auto && (state.connected || state.activeShares().isNotEmpty() || state.activeLinks().isNotEmpty())

    /** عند فتح التطبيق. */
    fun start() {
        scope.launch {
            delay(3_000)
            if (wanted) sync(manual = false)
        }
    }

    /** تغيّرت الملاحظات: مزامنة بعد نصف دقيقة من آخر تغيير. */
    fun changed(notes: List<Note>) {
        if (!wanted || notes == atSync) return
        pending?.cancel()
        pending = scope.launch {
            delay(30_000)
            sync(manual = false)
        }
    }

    fun deleted(id: String) = update { it.deleted(id, System.currentTimeMillis()) }

    private fun repos(): List<NotesRepo> = model.state.repos.mapNotNull { e -> e.remote?.let { NotesRepo(e.id, it.notesKey) } }

    fun keyOf(repoId: String): String? = model.state.repo(repoId)?.remote?.notesKey

    /** ملاحظات الآخرين في ملف [path] من [repoId]: للقراءة فقط. */
    fun sharedFor(repoId: String, path: String, own: List<Note>): List<Note> {
        val key = keyOf(repoId) ?: return emptyList()
        return SharedNotesView.forRepo(shared, state.links, repoId, key, own.mapTo(HashSet()) { it.id }).filter { it.path == path }
    }

    private fun api(a: HostAccount, token: String) = GitHubApi(token, HostApis.endpoints(a))

    suspend fun connect(passphrase: String) {
        val a = account ?: return say(noAccount())
        busy = true
        val result = withContext(Dispatchers.IO) { model.withAccount(a) { t -> NotesSync(api(a, t)).connect(passphrase) } }
        busy = false
        val c = result?.getOrElse { return say(error(it)) } ?: return say(noAccount())
        withContext(Dispatchers.IO) { vault.save(NotesCrypto.keyText(c.key)) }
        update { it.copy(accountId = a.id, gistId = c.gistId, lastError = null) }
        say(if (c.created) tr("فُعّلت المزامنة: أُنشئ gist سرّي في الحساب.", "Sync is on: a secret gist was made in your account.") else tr("فُعّلت المزامنة: انضم هذا الجهاز إلى gist الملاحظات.", "Sync is on: this device joined your notes gist."))
        sync(manual = true)
    }

    fun disconnect() {
        vault.clear()
        update { it.copy(gistId = null, lastSync = null, lastError = null) }
        say(tr("أُوقفت المزامنة على هذا الجهاز، ويبقى الـ gist وملاحظاته للأجهزة الأخرى.", "Sync stopped on this device. The gist and its notes stay for your other devices."))
    }

    fun setAuto(on: Boolean) = update { it.copy(auto = on) }

    /** مزامنة واحدة: ملاحظات المستخدم بين أجهزته، ثم ما يشاركه، ثم روابط الآخرين. */
    suspend fun sync(manual: Boolean) {
        if (!lock.tryLock()) return
        busy = true
        try {
            val s = state
            val a = account
            var failure: Throwable? = null
            var received = 0
            if (s.connected && a != null && a.id == s.accountId) {
                val key = withContext(Dispatchers.IO) { vault.load() }?.let(NotesCrypto::keyOf)
                if (key == null) {
                    update { it.copy(gistId = null) }
                    return say(tr("مفتاح المزامنة لا يُفتح على هذا الجهاز: تلزم عبارة المرور من جديد.", "The sync key cannot be opened on this device: enter the passphrase again."))
                }
                val snapshot = model.notes
                val repos = repos()
                val r = withContext(Dispatchers.IO) { model.withAccount(a) { t -> NotesSync(api(a, t)).sync(s.gistId!!, key, repos, snapshot, s) } }
                r?.onSuccess { res ->
                    model.replaceNotes(NotesMerge.rebase(snapshot, model.notes, res.notes))
                    update { it.after(res.state) }
                    received = res.received
                }?.onFailure { failure = it }
            }
            if (a != null) pushShares(a)?.let { failure = failure ?: it }
            refreshLinks(null)
            atSync = model.notes
            val f = failure
            if (f != null) {
                update { it.copy(lastError = error(f)) }
                if (manual) say(error(f))
            } else if (manual) {
                say(tr("زُومنت الملاحظات ($received وصلت أو تغيّرت).", "Notes synced ($received received or changed)."))
            }
        } finally {
            busy = false
            lock.unlock()
        }
    }

    private suspend fun pushShares(a: HostAccount): Throwable? {
        val repos = repos()
        var failure: Throwable? = null
        for (sh in state.activeShares().filter { it.ownedBy(a) }) {
            val ids = repos.filter { it.key == sh.repo }.mapTo(HashSet()) { it.id }
            if (ids.isEmpty()) continue
            val bundle = NotesSharing.bundleOf(sh.repo, model.notes.filter { it.repoId in ids }, a.login, a.name, System.currentTimeMillis())
            val last = state.sent[sh.gistId]
            val r = withContext(Dispatchers.IO) { model.withAccount(a) { t -> NotesSharing(api(a, t)).push(sh, bundle, last) } }
            r?.onSuccess { print ->
                update { st ->
                    if (print == null) st.copy(shares = st.shares.map { if (it.gistId == sh.gistId) it.copy(removed = true, at = System.currentTimeMillis()) else it }, sent = st.sent - sh.gistId)
                    else st.copy(sent = st.sent + (sh.gistId to print))
                }
            }?.onFailure { failure = it }
        }
        return failure
    }

    private suspend fun refreshLinks(only: String?) {
        val accounts = model.state.accounts
        for (l in state.activeLinks().filter { only == null || it.gistId == only }) {
            val base = NotesLinks.apiBase(l.url, accounts) ?: continue
            val acc = NotesLinks.accountFor(l.url, accounts)
            val result = withContext(Dispatchers.IO) {
                acc?.let { a -> model.withAccount(a) { t -> NotesSharing(api(a, t)).read(l) } }
                    ?: runCatching { NotesSharing(GitHubApi("", GitHubEndpoints(apiBase = base))).read(l) }
            }
            val now = System.currentTimeMillis()
            updateShared { list ->
                val old = list.firstOrNull { it.gistId == l.gistId }
                val next = result.fold({ b -> SharedNotes(l.gistId, b, now, null) }, { e -> SharedNotes(l.gistId, old?.bundle, old?.fetchedAt, linkError(e)) })
                list.filterNot { it.gistId == l.gistId } + next
            }
        }
    }

    /** يضيف رابط ملاحظات غيره ويقرؤه. false إن لم يكن رابط ملاحظات. */
    suspend fun addLink(text: String): Boolean {
        val link = NotesLinks.parse(text, System.currentTimeMillis())
        if (link == null || NotesLinks.apiBase(link.url, model.state.accounts) == null) {
            say(tr("ليس رابط ملاحظات: هو عنوان الـ gist ثم ‎#notes-key=…", "Not a notes link: it is the gist’s address followed by #notes-key=…"))
            return false
        }
        if (state.activeShares().any { it.gistId == link.gistId }) {
            say(tr("هذه مشاركة من الحساب نفسه.", "This is your own share."))
            return false
        }
        update { s -> s.copy(links = s.links.filterNot { it.gistId == link.gistId } + link) }
        busy = true
        refreshLinks(link.gistId)
        busy = false
        val got = shared.firstOrNull { it.gistId == link.gistId }
        val b = got?.bundle
        say(
            if (b != null) tr("أُضيفت ${b.notes.size} ملاحظة من ${b.authorName ?: b.author ?: "?"}.", "Added ${b.notes.size} notes by ${b.authorName ?: b.author ?: "?"}.")
            else got?.error ?: tr("الرابط لم يعد يعمل: أُوقفت المشاركة.", "The link no longer works: the share was stopped."),
        )
        return true
    }

    fun setLinkHidden(gistId: String, hidden: Boolean) = update { s ->
        s.copy(links = s.links.map { if (it.gistId == gistId) it.copy(hidden = hidden, at = System.currentTimeMillis()) else it })
    }

    fun removeLink(gistId: String) {
        update { s -> s.copy(links = s.links.map { if (it.gistId == gistId) it.copy(removed = true, at = System.currentTimeMillis()) else it }) }
        updateShared { list -> list.filterNot { it.gistId == gistId } }
    }

    /** يشارك ملاحظات المستودع [repoId] برابط يُنسخ؛ مشاركة قائمة: يُنسخ رابطها. */
    suspend fun share(repoId: String) {
        val key = keyOf(repoId) ?: return say(tr("هذا المستودع بلا رابط، فلا تُشارك ملاحظاته.", "This repository has no link: its notes cannot be shared."))
        state.shareOf(key)?.let { return copied(it.link) }
        val a = account ?: return say(noAccount())
        val ids = repos().filter { it.key == key }.mapTo(HashSet()) { it.id }
        val bundle = NotesSharing.bundleOf(key, model.notes.filter { it.repoId in ids }, a.login, a.name, System.currentTimeMillis())
        busy = true
        val result = withContext(Dispatchers.IO) { model.withAccount(a) { t -> NotesSharing(api(a, t)).share(bundle, a.apiBase) } }
        busy = false
        val share = result?.getOrElse { return say(error(it)) } ?: return say(noAccount())
        update { it.copy(shares = it.shares.filterNot { s -> s.gistId == share.gistId } + share, sent = it.sent + (share.gistId to NotesSharing.fingerprint(bundle))) }
        copied(share.link)
        if (state.connected) sync(manual = false)
    }

    private fun copied(link: String) {
        copy(link)
        say(tr("نُسخ رابط الملاحظات: يُرسل لمن يُراد أن يراها.", "Notes link copied: send it to whoever should see them."))
    }

    suspend fun stopSharing(gistId: String) {
        val share = state.shares.firstOrNull { it.gistId == gistId } ?: return
        val a = gitHubAccounts.firstOrNull { share.ownedBy(it) } ?: account ?: return say(noAccount())
        busy = true
        val result = withContext(Dispatchers.IO) { model.withAccount(a) { t -> NotesSharing(api(a, t)).stop(share) } }
        busy = false
        result?.exceptionOrNull()?.let { return say(error(it)) }
        update { s -> s.copy(shares = s.shares.map { if (it.gistId == gistId) it.copy(removed = true, at = System.currentTimeMillis()) else it }, sent = s.sent - gistId) }
        say(tr("أُوقفت المشاركة: الرابط لم يعد يعمل.", "Sharing stopped: the link no longer works."))
        if (state.connected) sync(manual = false)
    }

    private fun say(text: String) {
        model.message = text
    }

    private fun noAccount() = tr("يلزم حساب GitHub أولاً (زر الحسابات في الأعلى): فيه يُحفظ الـ gist.", "Add a GitHub account first (the Accounts button at the top): the gist lives in it.")

    private fun error(e: Throwable): String = when {
        e is NotesCryptoException && e.wrongKey -> tr("عبارة المرور لا تفتح ملاحظات هذا الحساب.", "Wrong passphrase for this account’s notes.")
        e is NotesCryptoException -> tr("في gist الملاحظات ما لم يكتبه التطبيق.", "The notes gist holds something the app did not write.")
        e is GitHubException && (e.kind == GitHubErrorKind.FORBIDDEN || e.kind == GitHubErrorKind.NOT_FOUND) ->
            tr("الحساب لا يملك صلاحية كتابة gist. انظر «السماح بـ gist» في الإعدادات ← الملاحظات.", "The account may not write gists. See “Allowing gists” in Settings → Notes.")
        e is GitHubException && e.kind == GitHubErrorKind.NETWORK -> tr("لا اتصال: تُزامَن الملاحظات لاحقاً.", "No connection: notes will sync later.")
        else -> tr("فشلت مزامنة الملاحظات: ${e.message ?: e.javaClass.simpleName}", "Notes sync failed: ${e.message ?: e.javaClass.simpleName}")
    }

    private fun linkError(e: Throwable): String = when {
        e is NotesCryptoException -> tr("مفتاح الرابط لا يفتح هذه الملاحظات.", "The link’s key does not open these notes.")
        e is GitHubException && e.kind == GitHubErrorKind.NOT_FOUND -> tr("الرابط لم يعد يعمل: أُوقفت المشاركة.", "The link no longer works: the share was stopped.")
        e is GitHubException && e.kind == GitHubErrorKind.NETWORK -> tr("لا اتصال: تُزامَن الملاحظات لاحقاً.", "No connection: notes will sync later.")
        else -> tr("فشلت قراءة الرابط: ${e.message ?: e.javaClass.simpleName}", "Reading the link failed: ${e.message ?: e.javaClass.simpleName}")
    }
}
