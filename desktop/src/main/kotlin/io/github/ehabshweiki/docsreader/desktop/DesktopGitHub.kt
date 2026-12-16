package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ehabshweiki.docsreader.core.Account
import io.github.ehabshweiki.docsreader.core.DevicePoll
import io.github.ehabshweiki.docsreader.core.FileChange
import io.github.ehabshweiki.docsreader.core.FileCompare
import io.github.ehabshweiki.docsreader.core.GitHubApi
import io.github.ehabshweiki.docsreader.core.GitHubAuth
import io.github.ehabshweiki.docsreader.core.GitHubErrorKind
import io.github.ehabshweiki.docsreader.core.GitHubException
import io.github.ehabshweiki.docsreader.core.GitHubItem
import io.github.ehabshweiki.docsreader.core.GitHubLinks
import io.github.ehabshweiki.docsreader.core.RepoSite
import io.github.ehabshweiki.docsreader.core.WebLinks
import io.github.ehabshweiki.docsreader.core.ItemDocs
import io.github.ehabshweiki.docsreader.core.ItemEntry
import io.github.ehabshweiki.docsreader.core.ItemsProblem
import io.github.ehabshweiki.docsreader.core.Location
import io.github.ehabshweiki.docsreader.core.Reachable
import io.github.ehabshweiki.docsreader.core.RepoEntry
import io.github.ehabshweiki.docsreader.core.TokenSet
import io.github.ehabshweiki.docsreader.core.withGit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * GitHub على سطح المكتب (P5.3): الحساب ودخوله، ومستودعاته، والـ Issues والـ Pull Requests للمستودع
 * المختار. القرارات والطلبات من core كما في أندرويد ([GitHubApi]، [ItemDocs]، [GitHubLinks]، [ItemsProblem])؛
 * هنا حالتها للنافذة ونصوصها بالعربية.
 */
class DesktopGitHub(private val model: DesktopModel) {

    val account: Account? get() = model.state.account

    /** هذا البناء يعرف الدخول برمز قصير (معرّف تطبيق GitHub فيه). */
    val canUseApp: Boolean get() = DesktopBuild.clientId != null

    /** صفحة GitHub التي يُختار فيها ما يصل إليه التطبيق من مستودعات. */
    val chooseReposUrl: String? get() = DesktopBuild.appSlug?.let { "${model.endpoints.loginBase}/apps/$it/installations/new" }

    fun onGitHub(entry: RepoEntry): Boolean = GitHubLinks.onGitHub(entry, model.endpoints)

    /** ما يُعرض في الشريط الجانبي لهذا المستودع: الملفات لمستودع خارج GitHub، وقائمة الـ Pull Requests إن لم تبقَ ملفات مفتوحة. */
    fun paneFor(entry: RepoEntry): Pane = when {
        // ما تغيّر في آخر تحديث، لأي مستودع، ما دامت قائمته له
        pane == Pane.UPDATE -> if (model.updateFiles?.repoId == entry.id) Pane.UPDATE else Pane.FILES
        // تعليقات المستودع تُكتب وتُعرض لأي مستودع؛ إرسالها لمستودعات GitHub وحدها
        pane == Pane.COMMENTS -> Pane.COMMENTS
        // سجلّ المستودع وملفات commit منه (P5.7)، لأي مستودع، ما داما له
        pane == Pane.LOG -> if (model.commits.log?.repoId == entry.id) Pane.LOG else Pane.FILES
        pane == Pane.COMMIT -> if (model.commits.changes?.repoId == entry.id) Pane.COMMIT else Pane.FILES
        !onGitHub(entry) -> Pane.FILES
        pane == Pane.CHANGES && pullFiles == null -> Pane.PULLS
        else -> pane
    }

    // ───── الدخول ─────

    sealed interface SignIn {
        data object Idle : SignIn
        data object Checking : SignIn
        /** يكتب المستخدم [userCode] في [uri] على GitHub. */
        data class Device(val userCode: String, val uri: String) : SignIn
        data class Failed(val message: String) : SignIn
    }

    var signIn by mutableStateOf<SignIn>(SignIn.Idle)

    /**
     * الدخول بتطبيق GitHub: رمز قصير يكتبه المستخدم على GitHub في متصفحه، ثم يُسأل GitHub إلى أن يأذن.
     * يعمل في مجال من استدعاه: إلغاؤه (إغلاق النافذة أو «إلغاء») يوقف السؤال.
     */
    suspend fun signInWithGitHub() {
        val id = DesktopBuild.clientId ?: return
        signIn = SignIn.Checking
        val auth = GitHubAuth(id, model.endpoints)
        val code = withContext(Dispatchers.IO) { runCatching { auth.start() } }.getOrElse { e ->
            signIn = SignIn.Failed(signInError(e, pasted = false))
            return
        }
        signIn = SignIn.Device(code.userCode, code.verificationUri)
        var interval = code.interval
        while (true) {
            delay(interval * 1000L)
            if (System.currentTimeMillis() >= code.expiresAt) {
                signIn = SignIn.Failed("انتهت مهلة الرمز قبل الموافقة؛ «الدخول بحساب GitHub» يطلب رمزاً جديداً.")
                return
            }
            val poll = withContext(Dispatchers.IO) { runCatching { auth.poll(code) } }.getOrElse { e ->
                // انقطاع عابر والمستخدم في المتصفح: يُعاد السؤال إلى أن تنتهي مهلة الرمز
                if ((e as? GitHubException)?.kind == GitHubErrorKind.NETWORK) DevicePoll.Pending
                else {
                    signIn = SignIn.Failed(signInError(e, pasted = false))
                    return
                }
            }
            when (poll) {
                DevicePoll.Pending -> Unit
                is DevicePoll.SlowDown -> interval = poll.interval
                DevicePoll.Denied -> { signIn = SignIn.Failed("رُفض الطلب على GitHub."); return }
                DevicePoll.Expired -> { signIn = SignIn.Failed("انتهت مهلة الرمز قبل الموافقة؛ «الدخول بحساب GitHub» يطلب رمزاً جديداً."); return }
                is DevicePoll.Granted -> { finish(poll.tokens, viaApp = true); return }
            }
        }
    }

    /** الدخول برمز وصول شخصي لصقه المستخدم: يُتحقق منه عند GitHub ثم يُحفظ. */
    suspend fun signInWithToken(raw: String) {
        val token = raw.trim()
        if (token.isEmpty()) return
        signIn = SignIn.Checking
        finish(TokenSet(token), viaApp = false)
    }

    fun cancelSignIn() {
        if (signIn !is SignIn.Failed) signIn = SignIn.Idle
    }

    private suspend fun finish(tokens: TokenSet, viaApp: Boolean) {
        signIn = SignIn.Checking
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val account = GitHubApi(tokens.access, model.endpoints).user()
                model.session.set(tokens)
                // رمز التطبيق يتجدد وحده: موعد انتهائه لا يهم المستخدم
                if (viaApp) account.copy(viaApp = true, tokenExpiresAt = null) else account
            }
        }
        result.onSuccess { a ->
            model.updateState { it.copy(account = a) }
            signIn = SignIn.Idle
            reachable = null
            // ما قُرئ دون حساب يُقرأ من جديد بالحساب
            lists = emptyMap()
            items = emptyMap()
            model.message = "تمّ الدخول إلى GitHub باسم ${a.login}."
            // ما انتظر الدخول من تعليقات يُرسل، ونقاشات المستودعات تُقرأ بالحساب
            model.comments.resume()
            model.state.repos.forEach { model.comments.read(it.id) }
        }.onFailure { e -> signIn = SignIn.Failed(signInError(e, pasted = !viaApp)) }
    }

    private fun signInError(e: Throwable, pasted: Boolean): String = when ((e as? GitHubException)?.kind) {
        GitHubErrorKind.UNAUTHORIZED -> if (pasted) "لم يقبل GitHub هذا الرمز." else "رفض GitHub الدخول."
        GitHubErrorKind.NETWORK -> "لا يوجد اتصال بالخادم."
        GitHubErrorKind.RATE_LIMITED -> "GitHub يحدّ عدد الطلبات الآن؛ المحاولة ممكنة بعد دقائق."
        GitHubErrorKind.FORBIDDEN -> if (pasted) "فشلت العملية: ${e.message.orEmpty()}" else "الدخول برمز قصير غير مهيّأ في تطبيق GitHub (${e.message.orEmpty().substringBefore(':')}). الرمز الشخصي يعمل."
        else -> "فشلت العملية: ${e.message ?: e.javaClass.simpleName}"
    }

    /** يحذف الرمز من الجهاز. المستودعات المستنسخة تبقى للقراءة، وتحديث الخاص منها يطلب الدخول. */
    suspend fun signOut() {
        model.updateState { it.copy(account = null) }
        reachable = null
        lists = emptyMap()
        items = emptyMap()
        withContext(Dispatchers.IO) { model.session.clear() }
        model.message = "تمّ الخروج من GitHub، وحُذف الرمز من هذا الجهاز."
    }

    // ───── مستودعات الحساب ─────

    var reachable by mutableStateOf<Reachable?>(null)
        private set
    var reachableError by mutableStateOf<String?>(null)
        private set
    var reachableLoading by mutableStateOf(false)
        private set

    /** المستودعات التي يصل إليها الحساب: لتطبيق GitHub ما اختاره المستخدم له، وللرمز الشخصي مستودعاته. */
    suspend fun loadReachable() {
        val a = account ?: return
        if (reachableLoading) return
        reachableLoading = true
        reachableError = null
        val result = withContext(Dispatchers.IO) { model.withGitHub { it.reachable(a.viaApp) } }
        reachableLoading = false
        when {
            result == null -> reachableError = "انتهى الدخول إلى GitHub؛ يلزم الدخول من جديد."
            result.isSuccess -> reachable = result.getOrNull()
            else -> reachableError = problemText(result.exceptionOrNull())
        }
    }

    // ───── الـ Issues والـ Pull Requests ─────

    /** ما في الشريط الجانبي: الملفات، أو الـ Issues، أو الـ PRs، أو ملفات PR، أو التعليقات، أو ما تغيّر في آخر تحديث. */
    enum class Pane { FILES, ISSUES, PULLS, CHANGES, COMMENTS, UPDATE, LOG, COMMIT }

    var pane by mutableStateOf(Pane.FILES)

    /** القائمة المعروضة: المغلق بدل المفتوح، وكلمات البحث المرسلة. */
    var closed by mutableStateOf(false)
    var words by mutableStateOf("")

    data class ListKey(val repoId: String, val pulls: Boolean, val closed: Boolean, val words: String)

    data class ItemsView(
        val items: List<GitHubItem> = emptyList(),
        val page: Int = 0,
        val more: Boolean = false,
        val loading: Boolean = false,
        val error: String? = null,
    )

    data class ItemView(
        val item: GitHubItem? = null,
        val entries: List<ItemEntry> = emptyList(),
        val loading: Boolean = false,
        val error: String? = null,
        val readAt: Long = 0,
    )

    var lists by mutableStateOf<Map<ListKey, ItemsView>>(emptyMap())
        private set
    var items by mutableStateOf<Map<String, ItemView>>(emptyMap())
        private set

    /** صفحة معروفة دون سؤال GitHub: للفحص الآلي، حيث لا شبكة ولا حساب. */
    internal fun keep(loc: Location.Issue, view: ItemView) {
        items = items + (key(loc.repoId, loc.number) to view)
    }

    fun key(repoId: String, number: Int) = "$repoId#$number"

    fun currentKey(): ListKey? {
        val entry = model.selected ?: return null
        val pulls = when (pane) {
            Pane.ISSUES -> false
            Pane.PULLS -> true
            else -> return null
        }
        return ListKey(entry.id, pulls, closed, words.trim())
    }

    fun view(loc: Location.Issue): ItemView? = items[key(loc.repoId, loc.number)]

    /** يطلب من GitHub بحساب المستخدم إن دخل، وإلا بلا رمز (المستودعات العامة، بحدّ أدنى من الطلبات). */
    private fun <T> withGitHubOrPublic(block: (GitHubApi) -> T): Result<T> =
        model.withGitHub(block) ?: runCatching { block(GitHubApi("", model.endpoints)) }

    fun problemText(e: Throwable?): String = when (ItemsProblem.of(e, signedIn = account != null)) {
        ItemsProblem.ISSUES_OFF -> "الـ Issues معطّلة في هذا المستودع."
        ItemsProblem.NETWORK -> "لا يوجد اتصال بالخادم."
        ItemsProblem.RATE_LIMITED -> "GitHub يحدّ عدد الطلبات الآن؛ المحاولة ممكنة بعد دقائق."
        ItemsProblem.SIGN_IN_FOR_MORE -> "GitHub يحدّ الطلبات بلا حساب؛ تسجيل الدخول يرفع هذا الحد."
        ItemsProblem.NO_ACCESS -> "حساب GitHub لا يملك قراءة هذا المستودع."
        ItemsProblem.SIGN_IN_TO_READ -> "غير موجود، أو المستودع خاص: قراءته تحتاج تسجيل الدخول إلى GitHub."
        ItemsProblem.OTHER -> "فشلت العملية: ${e?.message ?: e?.javaClass?.simpleName.orEmpty()}"
    }

    /** يقرأ أول صفحة من القائمة المعروضة (أو التالية بـ [more]). ما قُرئ يبقى حتى يُطلب من جديد ([force]). */
    suspend fun loadList(more: Boolean = false, force: Boolean = false) {
        val k = currentKey() ?: return
        val remote = model.state.repo(k.repoId)?.remote ?: return
        val now = lists[k]
        if (now?.loading == true) return
        if (!more && !force && now != null && now.error == null) return
        val page = if (more) (now?.page ?: 0) + 1 else 1
        val before = if (more) now ?: ItemsView() else ItemsView()
        lists = lists + (k to before.copy(loading = true, error = null))
        val result = withContext(Dispatchers.IO) { withGitHubOrPublic { it.items(remote, k.pulls, k.closed, k.words, page) } }
        lists = lists + (k to result.fold(
            { p -> ItemsView((before.items + p.items).distinctBy { it.number }, page, p.more) },
            { e -> before.copy(loading = false, error = problemText(e)) },
        ))
    }

    /** يقرأ Issue أو Pull Request ومحادثته. */
    suspend fun loadItem(repoId: String, number: Int, force: Boolean = false) {
        val remote = model.state.repo(repoId)?.remote ?: return
        val k = key(repoId, number)
        val now = items[k]
        if (now?.loading == true) return
        if (!force && now?.item != null && now.error == null) return
        items = items + (k to (now ?: ItemView()).copy(loading = true, error = null))
        val result = withContext(Dispatchers.IO) {
            withGitHubOrPublic { api -> api.item(remote, number).let { item -> item to api.conversation(remote, item) } }
        }
        items = items + (k to result.fold(
            { (item, entries) -> ItemView(item, entries, readAt = System.currentTimeMillis()) },
            { e -> (items[k] ?: ItemView()).copy(loading = false, error = problemText(e)) },
        ))
    }

    /** يكتب تعليقاً في المحادثة بحساب المستخدم، ثم يقرؤها من جديد. صحيح إن أُرسل. */
    suspend fun reply(repoId: String, number: Int, body: String): Boolean {
        val remote = model.state.repo(repoId)?.remote ?: return false
        if (account == null) {
            model.message = "كتابة الرد تحتاج تسجيل الدخول إلى GitHub."
            return false
        }
        val result = withContext(Dispatchers.IO) { model.withGitHub { it.createIssueComment(remote, number, body.trim()) } }
        return when {
            result == null -> { model.message = "انتهى الدخول إلى GitHub؛ يلزم الدخول من جديد."; false }
            result.isSuccess -> {
                model.message = "أُرسل الرد."
                loadItem(repoId, number, force = true)
                true
            }
            else -> { model.message = problemText(result.exceptionOrNull()); false }
        }
    }

    /** ملفات Pull Request مقارنةً في التطبيق: بين نقطة تفرّعه وآخر commit فيه، كما يعرضها GitHub. */
    data class PullFiles(val repoId: String, val item: GitHubItem, val from: String, val to: String, val files: List<FileChange>)

    var pullFiles by mutableStateOf<PullFiles?>(null)
        private set

    /** يجلب فرع الـ Pull Request (`refs/pull/<n>/head`، ولو من fork) ثم يعرض ملفاته في الشريط الجانبي. */
    suspend fun openPullFiles(item: GitHubItem) {
        val loc = model.location as? Location.Issue ?: return
        val entry = model.state.repo(loc.repoId) ?: return
        val repo = model.repoForId(entry.id) ?: return
        if (model.progress != null) return
        model.progress = "يُجلب فرع #${item.number}…"
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val range = model.session.withGit(entry.url, model.endpoints, model.session.token()) { creds ->
                    repo.fetchPull(item.number, listOfNotNull(item.baseSha, item.base), creds)
                } ?: return@runCatching null
                val (from, to) = range.first.name to range.second.name
                PullFiles(entry.id, item, from, to, repo.changedFiles(from, to, withStats = true))
            }
        }
        model.progress = null
        result.onSuccess { files ->
            if (files == null) {
                model.message = "تعذّر جلب الـ Pull Request رقم ${item.number} من GitHub."
                return@onSuccess
            }
            pullFiles = files
            pane = Pane.CHANGES
        }.onFailure { e -> model.message = model.gitFailure(e) }
    }

    /** ملف من ملفات الـ Pull Request مقارنةً بما كان عند نقطة التفرّع. */
    fun openPullFile(change: FileChange, newTab: Boolean = false) {
        val p = pullFiles ?: return
        // الجانب القديم فرع الهدف عند نقطة التفرّع
        val diff = FileCompare.ofChange(p.repoId, change, p.from, p.to, p.item.base ?: p.from.take(7))
        if (newTab) model.openInNewTab(diff) else model.navigate(diff)
    }

    /** رابط إلى Issue أو Pull Request في المستودع المعروض نفسه: يُفتح في التطبيق. */
    fun itemLink(url: String): Location.Issue? {
        val entry = model.location?.repoId?.let { model.state.repo(it) } ?: model.selected ?: return null
        if (!onGitHub(entry)) return null
        val number = GitHubLinks.item(url, entry.remote) ?: return null
        return Location.Issue(entry.id, number)
    }

    fun openItem(number: Int, newTab: Boolean = false) {
        val entry = model.selected ?: return
        val loc = Location.Issue(entry.id, number)
        if (newTab) model.openInNewTab(loc) else model.navigate(loc)
    }

    fun webUrl(loc: Location.Issue): String? {
        val remote = model.state.repo(loc.repoId)?.remote ?: return null
        return GitHubLinks.item(model.endpoints.loginBase, remote, loc.number, view(loc)?.item?.pull == true)
    }

    fun listUrl(): String? {
        val k = currentKey() ?: return null
        val remote = model.state.repo(k.repoId)?.remote ?: return null
        return GitHubLinks.list(model.endpoints.loginBase, remote, k.pulls, k.closed, k.words)
    }

    /** صفحة المستودع على موقعه (GitHub أو GitLab أو غيرهما، P4.33). */
    fun repoUrl(entry: RepoEntry): String? = site(entry)?.let { WebLinks.at(it, entry, Location.Dir(entry.id)) }

    /** موقع المستودع على الويب، لاسم الزر وروابطه (P4.33)، بالدالة نفسها التي في أندرويد. */
    fun site(entry: RepoEntry): RepoSite? = WebLinks.site(entry, model.endpoints)

    /**
     * صفحة الموقع للموضع [loc] من المستودع [entry]: المجلد أو الملف أو المقارنة أو السجلّ (P4.28)، بصيغة
     * موقعه (P4.33)، بالدالة نفسها التي في أندرويد. null لمستودع بلا موقع.
     */
    fun pageAt(entry: RepoEntry, loc: Location): String? = site(entry)?.let { s ->
        WebLinks.at(s, entry, loc) { rev -> runCatching { model.repoForId(entry.id)?.parentOf(rev) }.getOrNull() }
    }

    /** ما هو معروض: الملف أو المقارنة أو الصفحة في التبويب، وإلا المجلد المفتوح في الشريط الجانبي. */
    fun pageHere(): String? {
        val loc = model.location
        val entry = loc?.repoId?.let { model.state.repo(it) }
        if (loc != null && entry != null) return pageAt(entry, loc)
        val selected = model.selected ?: return null
        return pageAt(selected, Location.Dir(selected.id, model.dir))
    }

    /** موقع المعروض، إن كان له موقع: يُعرض زرّه باسمه دون قراءة git في كل رسم. */
    fun siteHere(): RepoSite? = (model.location?.repoId?.let { model.state.repo(it) } ?: model.selected)?.let(::site)

    companion object {
        private val ARABIC = Locale.forLanguageTag("ar")
        private val TIME = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(ARABIC)

        /** كلمات صفحة الـ Issue بالعربية، كما في أندرويد (values-ar). */
        val WORDS = ItemDocs.Words(
            open = "مفتوح",
            closed = "مغلق",
            merged = "مدموج",
            draft = "مسودة",
            noDescription = "لا وصف.",
            approved = "موافقة",
            changesRequested = "طلب تغييرات",
            reviewed = "مراجعة",
            dismissed = "مراجعة مُلغاة",
            files = "ملفات",
            noComments = "لا تعليقات بعد.",
        )

        fun time(ms: Long): String = TIME.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

        /** ما يُعرض في مكان الصفحة قبل أن تُقرأ، أو حين تعذّرت قراءتها. */
        fun waiting(loc: Location.Issue, error: String?): String = "# #${loc.number}\n\n" + (error ?: "تُقرأ من GitHub…") + "\n"

        /** صفحة الـ Issue أو الـ Pull Request كما يعرضها العارض. */
        fun page(view: ItemView, entry: RepoEntry): String? {
            val item = view.item ?: return null
            return ItemDocs.markdown(item, view.entries, entry.remote, WORDS, ::time)
        }

        fun stateWord(item: GitHubItem): String = when {
            item.state == io.github.ehabshweiki.docsreader.core.ItemState.MERGED -> WORDS.merged
            item.state == io.github.ehabshweiki.docsreader.core.ItemState.CLOSED -> WORDS.closed
            item.draft -> WORDS.draft
            else -> WORDS.open
        }
    }
}
