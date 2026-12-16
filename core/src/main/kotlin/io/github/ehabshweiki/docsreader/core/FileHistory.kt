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
     * الملف وحده بين نسختين من سجلّه (P4.39، «مقارنة مع commit آخر» في سجلّ ملف): الأقدم أصل والأحدث وجهة،
     * كلٌّ بمساره في الـ commit الخاص به فتتبع المقارنة إعادة التسمية. [list] السجلّ كما يُعرض (الأحدث أولاً)
     * ومنه يُعرف الأقدم؛ فإن لم يكن أحدهما فيه فبوقته.
     */
    fun between(repoId: String, a: FileCommit, b: FileCommit, list: List<FileCommit>): Location.Diff {
        val ia = list.indexOfFirst { it.commit.id == a.commit.id }
        val ib = list.indexOfFirst { it.commit.id == b.commit.id }
        val aOlder = if (ia >= 0 && ib >= 0) ia > ib else a.commit.time < b.commit.time
        val (older, newer) = if (aOlder) a to b else b to a
        return Location.Diff(
            repoId,
            newer.path,
            newer.commit.id,
            baseRev = older.commit.id,
            basePath = older.path,
            baseLabel = older.commit.shortId + " " + older.commit.shortMessage.take(40),
        )
    }

    /**
     * لمسة قصيرة على السطر [index] من سجلّ ملف (P4.39): الملف بين نسخته في ذلك الـ commit والمرجع. المرجع
     * أول السجلّ ([refIndex] 0) ما لم يُختر غيره، وهو النسخة الحالية: الملف المفتوح نفسه ([path] بنسخة [rev]،
     * null رأس الفرع)، فتبقى المقارنة عليه. ولمسة على المرجع نفسه تعرض ما غيّره commitه. null إن لم يكن السطر.
     */
    fun tap(repoId: String, path: String, rev: String?, list: List<FileCommit>, index: Int, refIndex: Int = 0): Location.Diff? {
        val fc = list.getOrNull(index) ?: return null
        val ref = list.getOrNull(refIndex) ?: list.firstOrNull() ?: return null
        return when {
            fc.commit.id == ref.commit.id -> withPrevious(repoId, fc, list.getOrNull(index + 1))
            ref.commit.id == list.first().commit.id -> withCurrent(repoId, path, rev, fc)
            else -> between(repoId, fc, ref, list)
        }
    }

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
