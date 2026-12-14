package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundUpdatesTest {
    private val hour = BackgroundUpdates.HOUR
    private val now = 1_800_000_000_000L

    private fun entry(id: String, fetched: Long? = now - 10 * hour, update: UpdateRecord? = null) =
        RepoEntry(id, "repo-$id", "https://github.com/o/$id", "main", id, addedAt = 0, lastFetchedAt = fetched, lastUpdate = update)

    private fun record(from: String?, to: String, unseen: Boolean, at: Long = now, files: Int = 1) =
        UpdateRecord("main", from, to, at, files, unseen = unseen)

    @Test
    fun aRepositoryIsCheckedOnlyAfterHalfTheTimeAndNeverBeforeItsFirstUpdate() {
        val every6 = BackgroundUpdates(enabled = true, everyHours = 6)
        assertFalse("a clone that did not finish", every6.due(entry("a", fetched = null), now))
        assertFalse("updated two hours ago", every6.due(entry("a", fetched = now - 2 * hour), now))
        assertTrue("three hours ago", every6.due(entry("a", fetched = now - 3 * hour), now))
        // مدة خارج الخيارات (ملف حالة معدَّل) تُحصر فيها
        assertEquals(24 * hour, BackgroundUpdates(everyHours = 100).intervalMs)
        assertEquals(1 * hour, BackgroundUpdates(everyHours = 0).intervalMs)
    }

    @Test
    fun anUpdateContinuesFromOneTheUserHasNotSeen() {
        val unseen = record("c0", "c1", unseen = true)
        assertEquals("c0", updateStart(unseen, "main", "c1"))
        assertEquals("seen: from the last fetch", "c1", updateStart(unseen.copy(unseen = false), "main", "c1"))
        assertEquals("another branch", "c1", updateStart(unseen, "dev", "c1"))
        assertEquals("not where it ended (history rewritten)", "c9", updateStart(unseen, "main", "c9"))
        assertEquals("c1", updateStart(null, "main", "c1"))
    }

    @Test
    fun aNoticeComesOnlyWithSomethingNewAndNamesEverythingUnseen() {
        val oldNews = entry("a", update = record("c0", "c1", unseen = true, at = now - hour))
        val seen = entry("b", update = record("d0", "d1", unseen = false))
        // لا جديد في هذا الفحص: لا إشعار، ولو بقي ما لم يُرَ من فحص سابق
        assertNull(updateNotice(listOf(oldNews, seen), listOf(oldNews, seen)))
        // جديد في مستودع لم يُرَ ما قبله: يُذكر الاثنان، الأحدث أولاً
        val fresh = entry("b", update = record("d1", "d2", unseen = true, at = now, files = 3))
        val notice = updateNotice(listOf(oldNews, seen), listOf(oldNews, fresh))!!
        assertEquals(listOf("b", "a"), notice.changes.map { it.repoId })
        assertEquals(4, notice.files)
        assertNull(notice.single)
        // مستودع واحد: يفتح الإشعار تغييراته
        val only = updateNotice(listOf(seen), listOf(fresh))!!
        assertEquals("b", only.single!!.repoId)
        // ما حدّثه المستخدم بنفسه (مرئي) لا يُخبَر به
        assertNull(updateNotice(listOf(seen), listOf(entry("b", update = record("d1", "d2", unseen = false)))))
    }

    @Test
    fun anOldStateLoadsWithBackgroundUpdatesOffAndTheSettingsSurviveARoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; classDiscriminator = "type" }
        val old = json.decodeFromString(ViewSettings.serializer(), """{"fontSize":18}""")
        assertEquals(BackgroundUpdates(), old.background)
        assertFalse(old.background.enabled)
        val on = old.copy(background = BackgroundUpdates(enabled = true, everyHours = 12, unmeteredOnly = true))
        assertEquals(on, json.decodeFromString(ViewSettings.serializer(), json.encodeToString(ViewSettings.serializer(), on)))
        val rec = json.decodeFromString(UpdateRecord.serializer(), """{"branch":"main","fromRev":"c0","toRev":"c1","at":1,"changedFiles":2}""")
        assertFalse(rec.unseen)
    }
}
