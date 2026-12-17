package io.github.ehabshweiki.repolens

import android.app.Application
import io.github.ehabshweiki.repolens.core.AccountSessions
import io.github.ehabshweiki.repolens.core.AppState
import io.github.ehabshweiki.repolens.core.CommentStore
import io.github.ehabshweiki.repolens.core.NoteStore
import io.github.ehabshweiki.repolens.core.GitHubAuth
import io.github.ehabshweiki.repolens.core.GitHubEndpoints
import io.github.ehabshweiki.repolens.core.RemoteCommentStore
import io.github.ehabshweiki.repolens.core.RepoStorage
import io.github.ehabshweiki.repolens.core.StateStore
import io.github.ehabshweiki.repolens.data.RepoManager
import io.github.ehabshweiki.repolens.data.TokenStore
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

class RepoLensApp : Application() {
    lateinit var repos: RepoManager
        private set
    lateinit var store: StateStore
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
     * جلسة لكل حساب (P4.43)، واحدة في العملية: رمز كل حساب في ملف مشفَّر وحده بمفتاح وحده في Android Keystore
     * ([TokenStore.forAccount])، يُقرأ مرة ويبقى في الذاكرة، ويتجدد قبل انتهائه إن كان من تطبيق GitHub. رمز
     * التجديد لا يصلح إلا مرة، فلا تكون جلستان للحساب نفسه.
     */
    val sessions: AccountSessions by lazy {
        AccountSessions({ id -> TokenStore.forAccount(filesDir, id) }, { clientId?.let { GitHubAuth(it, endpoints) } })
    }

    override fun onCreate() {
        super.onCreate()
        repos = RepoManager(RepoStorage.reposRoot(filesDir), RepoStorage.localRoot(filesDir))
        store = StateStore(File(filesDir, "state.json"))
        comments = CommentStore(File(filesDir, "comments.json"))
        remoteComments = RemoteCommentStore(File(filesDir, "remote-comments.json"))
        notes = NoteStore(File(filesDir, "notes.json"))
    }
}
