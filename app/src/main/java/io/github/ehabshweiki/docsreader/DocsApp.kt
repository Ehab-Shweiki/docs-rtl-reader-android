package io.github.ehabshweiki.docsreader

import android.app.Application
import io.github.ehabshweiki.docsreader.core.CommentStore
import io.github.ehabshweiki.docsreader.core.RemoteCommentStore
import io.github.ehabshweiki.docsreader.core.StateStore
import io.github.ehabshweiki.docsreader.data.RepoManager
import io.github.ehabshweiki.docsreader.data.TokenStore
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

    override fun onCreate() {
        super.onCreate()
        repos = RepoManager(File(filesDir, "repos"))
        store = StateStore(File(filesDir, "state.json"))
        tokens = TokenStore(File(filesDir, "account.bin"))
        comments = CommentStore(File(filesDir, "comments.json"))
        remoteComments = RemoteCommentStore(File(filesDir, "remote-comments.json"))
    }
}
