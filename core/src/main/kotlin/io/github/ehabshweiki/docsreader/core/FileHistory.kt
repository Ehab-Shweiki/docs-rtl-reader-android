package io.github.ehabshweiki.docsreader.core

/**
 * ما يفتحه سطر من سجلّ ملف، و«ما تغيّر منذ آخر قراءة»: قرارات الشاشة نفسها في أندرويد وسطح المكتب.
 * السجلّ من [GitRepo.fileHistory]، الأحدث أولاً، والمسار في كل سطر مساره في ذلك الـ commit (يتبع إعادة التسمية).
 */
object FileHistory {

    /** الملف كما كان في هذا الـ commit. */
    fun version(repoId: String, fc: FileCommit): Location.File = Location.File(repoId, fc.path, fc.commit.id)

    /**
     * ما غيّره هذا الـ commit في الملف: نسخته مقارنةً بالـ commit الذي قبله. [older] السطر الذي تحته في
     * السجلّ، ومنه يُعرف مسار الملف قبل إعادة تسميته. لا أب له (أول commit): الملف كله مضاف.
     */
    fun withPrevious(repoId: String, fc: FileCommit, older: FileCommit?): Location.Diff {
        val parent = fc.commit.parents.firstOrNull()
        return Location.Diff(
            repoId,
            fc.path,
            fc.commit.id,
            baseRev = parent,
            basePath = older?.path ?: fc.path,
            baseLabel = parent?.take(7),
        )
    }

    /** الملف المفتوح ([path] بنسخة [rev]، null رأس الفرع) مقارنةً بنسخته في هذا الـ commit. */
    fun withCurrent(repoId: String, path: String, rev: String?, fc: FileCommit): Location.Diff = Location.Diff(
        repoId,
        path,
        rev,
        baseRev = fc.commit.id,
        basePath = fc.path,
        baseLabel = fc.commit.shortId + " " + fc.commit.shortMessage.take(40),
    )

    /**
     * آخر قراءة تُعرض لها «ما تغيّر منذ آخر قراءة»: السابقة إن اختلف محتوى الملف المعروض الآن [blob] عمّا
     * قُرئ فيها. null إن لم يُقرأ الملف قبل الآن، أو لم يتغيّر، أو لم يكن للمعروض محتوى (مقارنة، ملف محلي).
     */
    fun changedSinceRead(previous: ReadMark?, blob: String?): ReadMark? =
        previous?.takeIf { blob != null && it.blob != blob }

    /** الملف برأس الفرع مقارنةً بالنسخة التي قُرئ فيها آخر مرة. */
    fun sinceRead(repoId: String, path: String, mark: ReadMark, label: String): Location.Diff =
        Location.Diff(repoId, path, null, baseRev = mark.commit, baseLabel = label)

    /** الحالة بعد قراءة الملف في [commit] بمحتوى [blob]؛ هي نفسها إن لم يتغيّر المحتوى. */
    fun markRead(state: AppState, repoId: String, path: String, commit: String, blob: String, now: Long): AppState {
        val key = AppState.fileKey(repoId, path)
        if (state.readMarks[key]?.blob == blob) return state
        return state.copy(readMarks = state.readMarks + (key to ReadMark(commit, blob, now)))
    }
}
