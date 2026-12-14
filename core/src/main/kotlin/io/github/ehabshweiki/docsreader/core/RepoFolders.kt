package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.Serializable
import java.util.Locale

/** مجلد في الصفحة الرئيسية يجمع مستودعات. المستودع في مجلد واحد أو في المستوى الأعلى ([RepoEntry.folder]). */
@Serializable
data class RepoFolder(val id: String, val name: String, val createdAt: Long)

/** مجلد كما يُعرض: عدد مستودعاته، وكم منها فيه جديد لم يُرَ، وآخر فتح لأيٍّ منها. */
data class FolderSummary(val folder: RepoFolder, val repos: Int, val unseen: Int, val lastOpenedAt: Long?)

/** ما تعرضه الصفحة الرئيسية أو مجلد: المجلدات أولاً (في المستوى الأعلى فقط)، ثم المستودعات. */
data class HomeList(val folders: List<FolderSummary>, val repos: List<RepoEntry>)

/** المجلدات: دوالّ نقية على الحالة، بلا أندرويد، لتُختبر على JVM وتُستعمل في سطح المكتب كما هي. */
object RepoFolders {
    /** الاسم بلا مسافات زائدة. */
    fun cleanName(name: String): String = name.trim().replace(Regex("\\s+"), " ")

    /** مجلد باسم [name] (بلا اعتبار لحالة الأحرف)، إن وُجد. */
    fun named(state: AppState, name: String): RepoFolder? {
        val n = cleanName(name).lowercase(Locale.ROOT)
        return state.folders.firstOrNull { it.name.lowercase(Locale.ROOT) == n }
    }

    /**
     * ينشئ مجلداً ويعيد الحالة ومعرّفه. اسم فارغ لا ينشئ شيئاً (معرّف null)؛ واسم موجود يعيد المجلد
     * الموجود بدل أن يتكرر.
     */
    fun create(state: AppState, id: String, name: String, now: Long): Pair<AppState, String?> {
        val clean = cleanName(name)
        if (clean.isEmpty()) return state to null
        named(state, clean)?.let { return state to it.id }
        return state.copy(folders = state.folders + RepoFolder(id, clean, now)) to id
    }

    /** يغيّر اسم مجلد؛ الاسم الفارغ، أو اسم مجلد آخر، لا يغيّر شيئاً. */
    fun rename(state: AppState, id: String, name: String): AppState {
        val clean = cleanName(name)
        if (clean.isEmpty() || named(state, clean).let { it != null && it.id != id }) return state
        return state.copy(folders = state.folders.map { if (it.id == id) it.copy(name = clean) else it })
    }

    /** يزيل المجلد وحده: مستودعاته تعود إلى المستوى الأعلى، ولا يُحذف منها شيء. */
    fun delete(state: AppState, id: String): AppState = state.copy(
        folders = state.folders.filterNot { it.id == id },
        repos = state.repos.map { if (it.folder == id) it.copy(folder = null) else it },
    )

    /** ينقل مستودعاً إلى مجلد، أو إلى المستوى الأعلى بـ null. مجلد غير موجود لا ينقل إليه. */
    fun move(state: AppState, repoId: String, folderId: String?): AppState {
        if (folderId != null && state.folders.none { it.id == folderId }) return state
        return state.copy(repos = state.repos.map { if (it.id == repoId) it.copy(folder = folderId) else it })
    }

    /** المجلد الذي فيه المستودع فعلاً: مجلد حُذف (أو حالة من جهاز آخر) يعني المستوى الأعلى. */
    fun folderOf(state: AppState, repo: RepoEntry): RepoFolder? = repo.folder?.let { f -> state.folders.firstOrNull { it.id == f } }

    /**
     * ما يُعرض في المستوى الأعلى ([folder] = null): المجلدات ثم المستودعات التي ليست في مجلد؛ أو في
     * مجلد: مستودعاته وحدها. الترتيب نفسه للاثنين: بالإضافة (إنشاء المجلد)، أو بآخر فتح (لأحدث
     * مستودع فُتح فيه)، أو بالاسم.
     */
    fun list(state: AppState, folder: String?, sort: RepoSort, ascending: Boolean): HomeList {
        val known = state.folders.map { it.id }.toSet()
        val inFolder = state.repos.filter { it.folder != null && it.folder in known }.groupBy { it.folder!! }
        if (folder != null && folder in known) {
            return HomeList(emptyList(), RepoSorting.sort(inFolder[folder].orEmpty(), sort, ascending))
        }
        val summaries = state.folders.map { f ->
            val repos = inFolder[f.id].orEmpty()
            FolderSummary(
                f, repos.size,
                unseen = repos.count { it.lastUpdate?.unseen == true },
                lastOpenedAt = repos.mapNotNull { it.lastOpenedAt ?: it.addedAt }.maxOrNull(),
            )
        }
        val key: Comparator<FolderSummary> = when (sort) {
            RepoSort.ADDED -> compareBy { it.folder.createdAt }
            RepoSort.OPENED -> compareBy { it.lastOpenedAt ?: it.folder.createdAt }
            RepoSort.NAME -> compareBy { it.folder.name.lowercase(Locale.ROOT) }
        }
        val tie = compareBy<FolderSummary>({ it.folder.createdAt }, { it.folder.id })
        val folders = summaries.sortedWith((if (ascending) key else key.reversed()).then(tie))
        val top = state.repos.filter { it.folder == null || it.folder !in known }
        return HomeList(folders, RepoSorting.sort(top, sort, ascending))
    }
}
