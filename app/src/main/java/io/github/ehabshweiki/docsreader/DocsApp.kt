package io.github.ehabshweiki.docsreader

import android.app.Application
import io.github.ehabshweiki.docsreader.core.AppState
import io.github.ehabshweiki.docsreader.core.CommentStore
import io.github.ehabshweiki.docsreader.core.NoteStore
import io.github.ehabshweiki.docsreader.core.GitHubAuth
import io.github.ehabshweiki.docsreader.core.GitHubEndpoints
import io.github.ehabshweiki.docsreader.core.GitHubSession
import io.github.ehabshweiki.docsreader.core.RemoteCommentStore
import io.github.ehabshweiki.docsreader.core.RepoStorage
import io.github.ehabshweiki.docsreader.core.StateStore
import io.github.ehabshweiki.docsreader.data.RepoManager
import io.github.ehabshweiki.docsreader.data.TokenStore
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class DocsApp : Application() {
    lateinit var repos: RepoManager
        private set
    lateinit var store: StateStore
        private set
    lateinit var tokens: TokenStore
        private set
    lateinit var comments: CommentStore
        private set
    lateinit var remoteComments: RemoteCommentStore
        private set
    lateinit var notes: NoteStore
        private set

    /**
     * حالة التطبيق، واحدة في العملية: تقرؤها الواجهة ويكتب فيها التحديث في الخلفية، فلا تحفظ إحداهما
     * نسخة قديمة فوق ما كتبته الأخرى.
     */
    val state: MutableStateFlow<AppState> by lazy { MutableStateFlow(store.load()) }

    /** عناوين GitHub: الحقيقية دائماً في نسخة الإصدار. */
    val endpoints: GitHubEndpoints get() = DebugHooks.endpoints(this)

    /** معرّف تطبيق GitHub لتسجيل الدخول، أو null إن لم يُهيَّأ هذا البناء له. */
    val clientId: String? get() = DebugHooks.clientId(this)

    /**
     * جلسة الدخول، واحدة في العملية: الرمز يُقرأ من المخزن المشفَّر مرة ويبقى في الذاكرة، ويتجدد قبل
     * انتهائه إن كان من تطبيق GitHub. رمز التجديد لا يصلح إلا مرة، فلا تكون جلستان.
     */
    val session: GitHubSession by lazy { GitHubSession(tokens, { clientId?.let { GitHubAuth(it, endpoints) } }) }

    override fun onCreate() {
        super.onCreate()
        repos = RepoManager(RepoStorage.reposRoot(filesDir), RepoStorage.localRoot(filesDir))
        store = StateStore(File(filesDir, "state.json"))
        tokens = TokenStore(File(filesDir, "account.bin"))
        comments = CommentStore(File(filesDir, "comments.json"))
        remoteComments = RemoteCommentStore(File(filesDir, "remote-comments.json"))
        notes = NoteStore(File(filesDir, "notes.json"))
    }
}
