package io.github.ehabshweiki.repolens.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.ehabshweiki.repolens.core.FileKinds
import io.github.ehabshweiki.repolens.core.GitRepo
import io.github.ehabshweiki.repolens.core.LocalFiles
import io.github.ehabshweiki.repolens.core.NoteSelection
import io.github.ehabshweiki.repolens.core.LineRange
import io.github.ehabshweiki.repolens.core.PageChunks
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

data class DiffStats(val added: Int, val removed: Int, val modified: Int) {
    val total get() = added + removed + modified
}

/** ما يعرضه العارض حالياً، تقرؤه واجهة Compose (شريط الأدوات). */
class ViewerUi {
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    var stats by mutableStateOf<DiffStats?>(null)
    /** الاتجاه الفعلي للمستند (rtl/ltr) ومصدره (auto/manual/frontmatter). */
    var dir by mutableStateOf<String?>(null)
    /** شكل المقارنة المعروضة («inline» أو «split»)؛ null لغير المقارنات. */
    var layout by mutableStateOf<String?>(null)
    var dirSource by mutableStateOf<String?>(null)
    var changeIndex by mutableIntStateOf(-1)
    var changeTotal by mutableIntStateOf(0)
    /** يزيد مع كل عرض مكتمل: علامات التعليقات تُرسم من جديد بعده. */
    var renderCount by mutableIntStateOf(0)
    /** وضع التعليق: اللمسة تختار كتلة أو سطراً بدل فتح الروابط. */
    var commentMode by mutableStateOf(false)
    /** السطور المختارة في وضع التعليق (تبدأ من 1، والنهاية داخلة). */
    var selection by mutableStateOf<LineRange?>(null)
    /** عناصر أخرى اختيرت للتعليق نفسه، بعد العنصر الأول (selection). */
    var extras by mutableStateOf<List<LineRange>>(emptyList())
    /** true بعد «أضف عنصراً»: العارض ينتظر لمسة على عنصر جديد. */
    var adding by mutableStateOf(false)
    /** الجملة التي حدّدها المستخدم داخل العناصر المختارة؛ فارغة إن لم يحدّد شيئاً. */
    var selectedText by mutableStateOf("")
    /** معرّفات التعليقات التي لمس المستخدم شارتها. */
    var tappedComments by mutableStateOf<List<String>>(emptyList())
    /** العبارة التي يحدّدها المستخدم الآن خارج وضع التعليق، لملاحظة سريعة. */
    var noteSelection by mutableStateOf<NoteSelection?>(null)
    /** معرّفات الملاحظات التي لمس المستخدم عبارتها أو شارتها. */
    var tappedNotes by mutableStateOf<List<String>>(emptyList())
    /** حال كل ملاحظة في المعروض (same, changed, removed, gone)، كما وجدها العارض. */
    var noteStates by mutableStateOf<Map<String, String>>(emptyMap())
    /** حال كل عبارة من الملاحظة بترتيبها؛ لملاحظة على عدة عبارات. */
    var notePartStates by mutableStateOf<Map<String, List<String>>>(emptyMap())
    /** ما رسمه العارض من الملاحظات بالاختيار الحالي: إليه وحده «الانتقال إليها». */
    var drawnNotes by mutableStateOf<Set<String>>(emptySet())
    /** البحث داخل الملف: عدد التطابقات، والحالي منها (من 0، أو -1)، وسبب رفض تعبير نمطي. */
    var findCount by mutableIntStateOf(0)
    var findIndex by mutableIntStateOf(-1)
    var findError by mutableStateOf<String?>(null)
    /** تزيد كلما طلبت الصفحة فتح شريط البحث (Ctrl+F) أو إغلاقه (Escape). */
    var findOpenAsks by mutableIntStateOf(0)
    var findCloseAsks by mutableIntStateOf(0)

    fun reset() {
        commentMode = false
        selection = null
        extras = emptyList()
        adding = false
        selectedText = ""
        tappedComments = emptyList()
        noteSelection = null
        tappedNotes = emptyList()
        noteStates = emptyMap()
        notePartStates = emptyMap()
        drawnNotes = emptySet()
        loading = true
        error = null
        stats = null
        dir = null
        dirSource = null
        changeIndex = -1
        changeTotal = 0
        findCount = 0
        findIndex = -1
        findError = null
    }
}

/**
 * WebView يعرض الملفات بالشيفرة المشتركة (TypeScript). ملفات المستودع تُقدَّم من عناوين
 * https://appassets.androidplatform.net/repo/<id>/<rev>/<path> يعترضها التطبيق ويقرؤها من Git مباشرة.
 */
@SuppressLint("SetJavaScriptEnabled", "ViewConstructor")
class ViewerWebView(context: Context, val tabId: String, private val host: Host) : WebView(context) {

    interface Host {
        fun repoForId(id: String): GitRepo?

        /** ملف محلي (خارج git) أو، إن لم يوجد، الملف نفسه في git على رأس الفرع. */
        fun readLocal(repoId: String, path: String, version: Int? = null): ByteArray?
        /** [longPress]: ضغط مطوّل على الرابط، فتُعرض قائمته بدل فتحه. */
        fun onLink(tabId: String, target: JSONObject, longPress: Boolean)
        fun onScroll(tabId: String, y: Int)
        fun onBrokenAnchor(tabId: String, anchor: String)

        /** عروض أعمدة جدول غيّرها المستخدم في الملف المعروض (key: v0 للعرض، d0 للمقارنة). */
        fun onTableWidths(tabId: String, path: String, key: String, widths: List<Float?>)
    }

    companion object {
        const val HOST = "appassets.androidplatform.net"
        const val ORIGIN = "https://$HOST"
        fun rawBase(repoId: String) = "$ORIGIN/repo/$repoId"
        /** أطول ما يُنتظر فيه تصدير صفحة (صور كثيرة على هاتف بطيء). */
        const val EXPORT_TIMEOUT_MS = 60_000L
        private val SHA = Regex("^[0-9a-f]{40}$")
    }

    val ui = ViewerUi()
    private var ready = false
    private var pending: String? = null
    private var token = 0
    var shownKey: String? = null
        private set
    private val main = Handler(Looper.getMainLooper())

    /** تصدير جارٍ: أجزاء الصفحة كما تصل، وما يُستدعى بها أو بسبب فشلها. */
    private class Export(val done: (html: String?, error: String?) -> Unit) {
        var chunks: PageChunks? = null
    }
    private val exports = HashMap<Int, Export>()
    private var exportId = 0

    init {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        with(settings) {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            // الصفحة تتبع سمة التطبيق بنفسها عبر prefers-color-scheme
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
        }
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
        webViewClient = object : WebViewClientCompat() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (url.host != HOST) return null
                if (url.path?.startsWith("/repo/") == true) return serveRepo(url.pathSegments)
                return assets.shouldInterceptRequest(url)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                if (u.host == HOST) return false
                if (u.scheme == "http" || u.scheme == "https" || u.scheme == "mailto") {
                    host.onLink(tabId, JSONObject().put("kind", "external").put("url", u.toString()), false)
                }
                return true
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(this, "Bridge", setOf(ORIGIN)) { _, message, _, isMainFrame, _ ->
                if (isMainFrame) message.data?.let(::handle)
            }
        } else {
            addJavascriptInterface(JsBridge(), "Bridge")
        }
        loadUrl("$ORIGIN/assets/web/viewer.html")
    }

    private inner class JsBridge {
        @JavascriptInterface
        fun post(json: String) {
            main.post { handle(json) }
        }
    }

    private fun serveRepo(segments: List<String>): WebResourceResponse {
        // ["repo", id, rev, ...path]
        if (segments.size < 4) return notFound()
        val rev = segments[2]
        val path = segments.drop(3).joinToString("/")
        val bytes = try {
            if (LocalFiles.isLocalRev(rev)) host.readLocal(segments[1], path, LocalFiles.versionOf(rev))
            else host.repoForId(segments[1])?.readFile(rev, path)
        } catch (_: Exception) {
            null
        } ?: return notFound()
        val headers = mutableMapOf("Access-Control-Allow-Origin" to ORIGIN)
        if (SHA.matches(rev)) headers["Cache-Control"] = "max-age=31536000, immutable"
        val mime = FileKinds.mimeType(path)
        return WebResourceResponse(mime, if (mime.startsWith("text/")) "utf-8" else null, 200, "OK", headers, ByteArrayInputStream(bytes))
    }

    private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    private fun handle(json: String) {
        val msg = runCatching { JSONObject(json) }.getOrNull() ?: return
        when (msg.optString("type")) {
            "ready" -> {
                ready = true
                pending?.let { evaluateJavascript(it, null) }
                pending = null
            }
            "rendered" -> if (msg.optInt("token") == token) {
                ui.loading = false
                ui.error = null
                ui.dir = msg.optString("dir").ifEmpty { null }
                ui.dirSource = msg.optString("dirSource").ifEmpty { null }
                ui.stats = msg.optJSONObject("stats")?.let { DiffStats(it.optInt("added"), it.optInt("removed"), it.optInt("modified")) }
                ui.layout = msg.optString("layout").ifEmpty { null }
                ui.renderCount++
            }
            "error" -> if (msg.optInt("token") == token) {
                ui.loading = false
                ui.error = msg.optString("message")
            }
            "link" -> msg.optJSONObject("target")?.let { host.onLink(tabId, it, msg.optBoolean("longPress")) }
            "scroll" -> host.onScroll(tabId, msg.optInt("y"))
            // التنقل بين التغييرات: من السهمين، أو من نقرة نقطة في شريط التغييرات
            "change" -> {
                ui.changeIndex = msg.optInt("index", -1)
                ui.changeTotal = msg.optInt("total", 0)
            }
            "brokenAnchor" -> host.onBrokenAnchor(tabId, msg.optString("anchor"))
            "tableWidths" -> {
                val a = msg.optJSONArray("widths")
                val widths = (0 until (a?.length() ?: 0)).map { i -> if (a!!.isNull(i)) null else a.optDouble(i).toFloat() }
                host.onTableWidths(tabId, msg.optString("path"), msg.optString("key"), widths)
            }
            "select" -> if (ui.commentMode) {
                val line = msg.optInt("line")
                val lineEnd = msg.optInt("lineEnd")
                if (line >= 1 && lineEnd >= line) {
                    ui.selection = LineRange(line, lineEnd)
                    ui.extras = msg.optJSONArray("extras")?.let { a ->
                        (0 until a.length()).mapNotNull { i ->
                            a.optJSONObject(i)?.let { o ->
                                val l = o.optInt("line"); val e = o.optInt("lineEnd")
                                if (l >= 1 && e >= l) LineRange(l, e) else null
                            }
                        }
                    } ?: emptyList()
                    ui.adding = msg.optBoolean("adding")
                } else if (line == 0) {
                    ui.selection = null
                    ui.extras = emptyList()
                    ui.adding = false
                    ui.selectedText = ""
                }
            }
            "text" -> if (ui.commentMode) ui.selectedText = msg.optString("text")
            "found" -> {
                ui.findCount = msg.optInt("count")
                ui.findIndex = msg.optInt("index", -1)
                ui.findError = msg.optString("error").ifEmpty { null }
            }
            "findOpen" -> ui.findOpenAsks++
            "findClose" -> ui.findCloseAsks++
            "export" -> {
                val id = msg.optInt("id")
                val e = exports[id] ?: return
                val count = msg.optInt("count")
                if (count <= 0) return
                val chunks = e.chunks ?: PageChunks(count).also { e.chunks = it }
                val html = chunks.add(msg.optInt("index"), count, msg.optString("data")) ?: return
                exports.remove(id)
                e.done(html, null)
            }
            "exportError" -> exports.remove(msg.optInt("id"))?.done?.invoke(null, msg.optString("message"))
            "comments" -> msg.optJSONArray("ids")?.let { ids ->
                ui.tappedComments = (0 until ids.length()).map { ids.optString(it) }.filter { it.isNotEmpty() }
                // لوحة واحدة تحت العارض: لوحة التعليقات تغلق لوحة الملاحظات
                ui.tappedNotes = emptyList()
            }
            "noteSelect" -> {
                val line = msg.optInt("line")
                val lineEnd = msg.optInt("lineEnd")
                val phrase = msg.optString("phrase")
                ui.noteSelection = if (line >= 1 && lineEnd >= line && phrase.isNotBlank()) {
                    NoteSelection(line, lineEnd, phrase, msg.optInt("occurrence"), msg.optString("context"))
                } else {
                    null
                }
            }
            "notes" -> msg.optJSONArray("ids")?.let { ids ->
                ui.tappedNotes = (0 until ids.length()).map { ids.optString(it) }.filter { it.isNotEmpty() }
                ui.tappedComments = emptyList()
            }
            "noteStates" -> msg.optJSONObject("states")?.let { o ->
                ui.noteStates = o.keys().asSequence().associateWith { o.optString(it) }
                val parts = msg.optJSONObject("parts")
                ui.notePartStates = parts?.keys()?.asSequence()?.associateWith { id ->
                    val a = parts.optJSONArray(id)
                    if (a == null) emptyList() else (0 until a.length()).map { a.optString(it, "") }
                }.orEmpty()
                val drawn = msg.optJSONArray("drawn")
                ui.drawnNotes = if (drawn == null) emptySet() else (0 until drawn.length()).map { drawn.optString(it) }.toSet()
            }
        }
    }

    /** يعرض طلباً جديداً إن اختلف مفتاحه عمّا هو معروض (فلا يُعاد العرض مع كل إعادة تركيب للواجهة). */
    fun show(key: String, request: JSONObject, force: Boolean = false) {
        if (!force && key == shownKey) return
        shownKey = key
        token++
        request.put("token", token)
        ui.reset()
        val js = "window.viewer && window.viewer.open($request)"
        if (ready) evaluateJavascript(js, null) else pending = js
    }

    /** التغيير التالي (1) أو السابق (-1): الكلمات التي تغيّرت نفسها؛ ترتيبه وعدد المواضع يصلان برسالة change. */
    fun gotoChange(delta: Int) = call("gotoChange($delta)")

    private fun call(js: String) {
        if (ready) evaluateJavascript("window.viewer && window.viewer.$js", null)
    }

    /**
     * يصدّر المعروض صفحةً واحدة (HTML تُفتح في أي متصفح)، برأس [request] ({head, statLabels}).
     * [done] يُستدعى مرة على الخيط الرئيسي: بالصفحة، أو null وسبب الفشل (ومنه أن الصفحة لم تجب
     * في [EXPORT_TIMEOUT_MS]).
     */
    fun exportPage(request: JSONObject, done: (html: String?, error: String?) -> Unit) {
        if (!ready) return done(null, "viewer not ready")
        val id = ++exportId
        exports[id] = Export(done)
        evaluateJavascript("window.viewer && window.viewer.exportPage($id, $request)", null)
        main.postDelayed({ exports.remove(id)?.done?.invoke(null, "timeout") }, EXPORT_TIMEOUT_MS)
    }

    /** يبحث داخل المستند المعروض ويعلّم التطابقات؛ [scroll]: يُمرَّر إلى الحالي منها. */
    fun find(query: JSONObject, scroll: Boolean) = call("find($query, undefined, $scroll)")

    /** التطابق التالي (1) أو السابق (-1). */
    fun findStep(delta: Int) = call("findStep($delta)")

    fun findClear() = call("findClear()")

    fun setCommentMode(on: Boolean) {
        ui.commentMode = on
        if (!on) {
            ui.selection = null
            ui.extras = emptyList()
            ui.adding = false
            ui.selectedText = ""
        }
        call("setCommentMode($on)")
    }

    /** يوسّع السطور المختارة إلى الكتلة التالية (+1) أو يتراجع عن آخر توسيع (-1). */
    fun extendSelection(delta: Int) = call("extendSelection($delta)")

    /** يُبقي ما اختير ويطلب عنصراً آخر للتعليق نفسه. */
    fun addSelection() = call("addSelection()")

    /** يتراجع عن «أضف عنصراً»: آخر عنصر أُضيف يعود هو المختار الجاري. */
    fun undoAdd() = call("undoAdd()")

    /** يزيل من التعليق عنصراً (الجاري اختياره أو أحد الأخرى) بسطوره كما أبلغ بها العارض. */
    fun removeElement(range: LineRange) = call("removeElement(${range.line}, ${range.lineEnd})")

    /** علامات التعليقات على المعروض: [{id, line, lineEnd, type}]. */
    fun setComments(marks: JSONArray) = call("setComments($marks)")

    /**
     * الملاحظات السريعة على المعروض، عبارةً عبارة: [{id, part, parts, phrase, occurrence, context, line,
     * lineEnd}] أو {…, from, to} لما تغيّرت سطوره. [filter]: current أو previous أو both. يبلّغ العارض
     * حال كل ملاحظة وكل عبارة منها (noteStates).
     */
    fun setNotes(notes: JSONArray, filter: String) = call("setNotes($notes, ${JSONObject.quote(filter)})")

    /**
     * تُكتب ملاحظة على العبارة المحدَّدة: تبقى مظلَّلة حتى [releaseNoteSelection]. [key] يسمّيها لتُزال
     * وحدها بـ [dropNoteSelection] إن أُزيلت من الملاحظة قبل حفظها.
     */
    fun holdNoteSelection(key: String) = call("holdNoteSelection(${JSONObject.quote(key)})")

    fun dropNoteSelection(key: String) = call("dropNoteSelection(${JSONObject.quote(key)})")

    fun releaseNoteSelection() = call("releaseNoteSelection()")

    /** تُبرز عبارات الملاحظات [ids] كلها في المعروض (لا شيء: يُطفأ الإبراز). */
    fun focusNotes(ids: List<String>) = call("focusNotes(${JSONArray(ids)})")

    /** «الانتقال إليها»: يمرّر العارض إلى عبارة الملاحظة [id] المرسومة ويبرزها. */
    fun revealNote(id: String) = call("revealNote(${JSONObject.quote(id)})")

    /** يُفصل عن أي حاوية سابقة قبل إعادة استخدامه في شجرة Compose. */
    fun detach() {
        (parent as? ViewGroup)?.removeView(this)
    }
}

/** WebView واحد لكل تبويب، يبقى حياً عند التنقل بين الملفات فيه وعند تبديل التبويبات. */
class WebViewPool(private val context: Context, private val host: ViewerWebView.Host) {
    private val views = HashMap<String, ViewerWebView>()

    fun get(tabId: String): ViewerWebView = views.getOrPut(tabId) { ViewerWebView(context, tabId, host) }

    fun peek(tabId: String): ViewerWebView? = views[tabId]

    fun retainOnly(ids: Set<String>) {
        (views.keys - ids).forEach { id -> views.remove(id)?.let { it.detach(); it.destroy() } }
    }

    fun destroyAll() {
        views.values.forEach { it.detach(); it.destroy() }
        views.clear()
    }
}
