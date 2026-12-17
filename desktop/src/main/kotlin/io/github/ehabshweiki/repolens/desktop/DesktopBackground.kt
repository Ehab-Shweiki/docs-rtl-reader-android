package io.github.ehabshweiki.repolens.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.ehabshweiki.repolens.core.BackgroundUpdates
import io.github.ehabshweiki.repolens.core.UpdateNotice
import io.github.ehabshweiki.repolens.core.UpdateRecord
import io.github.ehabshweiki.repolens.core.updateNotice
import kotlinx.coroutines.delay

/**
 * التحديث في الخلفية على سطح المكتب (P5.4): فحص في موعده ما دام التطبيق يعمل، والنافذة ظاهرة أو في منطقة
 * الإشعارات. ما يُفحص وما يُخبَر به من `core` كما في أندرويد ([BackgroundUpdates.due] و[updateNotice])؛ هنا
 * المؤقّت ونص الإشعار. الجلب نفسه جلب «تحديث» ([DesktopModel.fetchRecord])، بقفل لكل مستودع.
 */
class DesktopBackground(private val model: DesktopModel) {
    /** آخر ما أُخبر به ولم يُفتح بعد: النقر على الإشعار يفتحه. */
    var notice by mutableStateOf<UpdateNotice?>(null)
        private set

    /** فحص جارٍ الآن. */
    var checking by mutableStateOf(false)
        private set

    /** متى انتهى آخر فحص؛ null قبل أول فحص في هذا التشغيل. */
    var lastCheckAt by mutableStateOf<Long?>(null)
        private set

    /**
     * فحص واحد: يجلب كل مستودع حان وقته (أو كلها إن [force]: «التحديث الآن» من أيقونة منطقة الإشعارات)،
     * ويسجّل الجديد «لم يُرَ بعد»، ثم يقرر الإشعار. مستودع تعذّر جلبه (بلا اتصال، أو يحتاج الدخول) يُترك
     * للفحص التالي، كما في أندرويد. يُستدعى من خيط الواجهة.
     */
    suspend fun check(force: Boolean = false, now: Long = System.currentTimeMillis()): UpdateNotice? {
        val settings = model.state.settings.background
        if ((!settings.enabled && !force) || checking) return null
        checking = true
        try {
            val before = model.state.repos
            val fetched = before.filter { force || settings.due(it, now) }
                .filter { model.fetchRecord(it.id, unseen = true).isSuccess }
                .map { it.id }
            lastCheckAt = System.currentTimeMillis()
            if (fetched.isNotEmpty()) {
                // كما بعد «تحديث»: ما انتظر في طابور الإرسال يُرسل، ونقاشات GitHub تُقرأ من جديد
                model.comments.resume()
                fetched.forEach { model.comments.read(it) }
            }
            val n = updateNotice(before, model.state.repos) ?: return null
            notice = n
            return n
        } finally {
            checking = false
        }
    }

    /**
     * المؤقّت: أول فحص بعد [START_DELAY_MS] من بدء التطبيق أو من تغيير الإعداد، ثم كل مدة. [notify] يُخبر
     * بما جاء (إشعار ويندوز ورسالة في النافذة). يعمل حتى يُلغى (الإعداد تغيّر أو أُغلق التطبيق).
     */
    suspend fun run(settings: BackgroundUpdates, notify: (UpdateNotice) -> Unit) {
        if (!settings.enabled) return
        delay(START_DELAY_MS)
        while (true) {
            check()?.let(notify)
            delay(settings.intervalMs)
        }
    }

    /**
     * يفتح ما أُخبر به: المستودع الأول (الأحدث) وقائمة ما تغيّر فيه منذ آخر مرة فُتح. ولأكثر من مستودع تبقى
     * علامة «جديد» على البقية في قائمة المستودعات.
     */
    suspend fun openNotice() {
        val n = notice ?: return
        notice = null
        val first = n.changes.firstOrNull() ?: return
        if (model.state.repo(first.repoId) == null) return
        model.openUpdate(first.repoId)
    }

    companion object {
        /** أول فحص بعد دقيقة: لا يزاحم فتح التطبيق، ولا يُجلب ما حُدّث للتو ([BackgroundUpdates.due]). */
        const val START_DELAY_MS = 60_000L

        /** عنوان الإشعار: المستودع وعدد ملفاته، أو عدد المستودعات. */
        fun title(n: UpdateNotice): String =
            n.single?.let { tr("تغيّر ${fileCount(it.record.changedFiles)} في ${it.name}", "${fileCount(it.record.changedFiles)} changed in ${it.name}") }
                ?: tr("مستودعات فيها تغييرات جديدة: ${n.changes.size}", "Repositories with new changes: ${n.changes.size}")

        /** نص الإشعار: «منذ آخر مرة فُتح» وأعداد السطور، أو سطر لكل مستودع. */
        fun text(n: UpdateNotice): String =
            n.single?.let { listOfNotNull(tr("منذ آخر مرة فُتح", "Since last opened"), counts(it.record)).joinToString(" · ") }
                ?: n.changes.joinToString("\n") { listOfNotNull("${it.name}: ${fileCount(it.record.changedFiles)}", counts(it.record)).joinToString(" ") }

        /** المدة بين فحصين كما تُعرض في الإعدادات. */
        fun hoursLabel(h: Int): String = when (h) {
            1 -> tr("ساعة", "1 hour")
            2 -> tr("ساعتان", "2 hours")
            24 -> tr("يوم", "1 day")
            in 3..10 -> tr("$h ساعات", "$h hours")
            else -> tr("$h ساعة", "$h hours")
        }

        /** الأسطر المضافة والمحذوفة، من اليسار إلى اليمين. */
        private fun counts(r: UpdateRecord): String? =
            if (r.added == null || r.removed == null) null else ltr("+${r.added} −${r.removed}")
    }
}
