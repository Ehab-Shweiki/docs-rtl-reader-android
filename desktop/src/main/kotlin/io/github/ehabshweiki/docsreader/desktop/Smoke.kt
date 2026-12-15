package io.github.ehabshweiki.docsreader.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.awt.Rectangle
import java.awt.Robot
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * فحص آلي للتطبيق كما هو: يستنسخ مستودعاً (رابطاً أو مجلداً محلياً) في مجلد مؤقت بالنافذة نفسها، ويفتح
 * ملفاً فيه، وينتظر أن يرسمه العارض، ثم يطبع سطراً `SMOKE {...}` بما في الصفحة (وصورة النافذة إن طُلبت).
 * ثم يفتح سجلّ الملف ويعرض ما غيّره آخر commit له أب، كما يفعل المستخدم من لوحة السجلّ، ويطبع سطراً
 * `SMOKE diff {...}` (وصورة ثانية باسم ‎-diff). ثم يبحث في النص عن كلمة من الملف ويفتح سطرها (`SMOKE find`)،
 * ويصدّر المعروض صفحةً (`SMOKE export`)، وينسخ الملف ملفاً محلياً بجانبه ويعرضه ويُظهر الشجرة (`SMOKE local`
 * و`SMOKE tree`). يخرج: 0 إن رُسم كل ذلك، و1 إن فشل أو تأخّر.
 * لا يمسّ بيانات المستخدم إلا ملفات Chromium المفكوكة.
 */
object Smoke {
    private const val TIMEOUT_MS = 180_000L

    /**
     * ما يُقرأ من الصفحة بعد الرسم: الاتجاه، والعناوين، والجداول، والمعادلات، والمخططات، والصور التي لم
     * تُحمَّل، وأول النص. المخططات والصور تأتي بعد الرسم، فينتظر حتى تستقر (8 ثوان على الأكثر).
     */
    private const val PROBE = """(function(){var c=document.getElementById('content');var t0=Date.now();
function pending(){var b=c.querySelectorAll('.mermaid-block');var n=0;for(var i=0;i<b.length;i++){if(!b[i].querySelector('.mermaid-svg,.mermaid-error')&&!b[i].classList.contains('mermaid-failed'))n++;}
var im=c.querySelectorAll('img');for(var j=0;j<im.length;j++){if(!im[j].complete)n++;}return n;}
function report(){var imgs=c.querySelectorAll('img');var broken=0;for(var i=0;i<imgs.length;i++){if(imgs[i].complete&&imgs[i].naturalWidth===0)broken++;}
window.Bridge.postMessage(JSON.stringify({type:'probe',direction:getComputedStyle(c).direction,headings:c.querySelectorAll('h1,h2,h3').length,
tables:c.querySelectorAll('table').length,katex:c.querySelectorAll('.katex').length,mermaid:c.querySelectorAll('.mermaid-svg svg').length,
mermaidErrors:c.querySelectorAll('.mermaid-error').length,images:imgs.length,brokenImages:broken,width:window.innerWidth,
changes:c.querySelectorAll('.diff-block,.sbs-chg').length,
firstHeading:(c.querySelector('h1,h2')||{}).textContent||'',text:c.innerText.slice(0,120)}));}
(function wait(){if(pending()===0||Date.now()-t0>8000)report();else setTimeout(wait,200);})();})()"""

    fun run(args: List<String>, userBase: File): Int {
        if (args.size < 2) {
            System.err.println("usage: --smoke <git-url-or-dir> <path> [out.png]")
            return 2
        }
        val source = args[0].let { if (File(it).isDirectory) "file://" + File(it).absoluteFile.invariantSeparatorsPath.let { p -> if (p.startsWith("/")) p else "/$p" } else it }
        val path = args[1]
        val shot = args.getOrNull(2)?.let(::File)
        val temp = Files.createTempDirectory("docs-reader-smoke").toFile()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            println("SMOKE uncaught on ${t.name}: $e")
            e.stackTrace.take(8).forEach { println("SMOKE   at $it") }
        }
        thread(isDaemon = true) {
            Thread.sleep(TIMEOUT_MS)
            println("SMOKE timeout after ${TIMEOUT_MS / 1000}s")
            exitProcess(1)
        }
        val started = System.currentTimeMillis()
        val cef = Chromium.init(userBase) { state, percent -> println("Chromium: $state ${if (percent >= 0) "${percent.toInt()}%" else ""}") }
        println("SMOKE chromium ready in ${System.currentTimeMillis() - started} ms")
        var code = 1
        // 0: الملف، 1: مقارنته بما قبل آخر commit غيّره، 2: كلمة منه بحثاً في النص، ثم سطرها مفتوحاً والبحث فيه جارٍ،
        // 4: تصديره ونسخه ملفاً محلياً، 5: الملف المحلي مرسوماً
        var phase = 0
        var word: String? = null
        application(exitProcessOnExit = false) {
            val model = remember { DesktopModel(temp) }
            val window = remember { arrayOfNulls<java.awt.Window>(1) }
            val viewer = remember {
                lateinit var v: ChromiumViewer
                v = ChromiumViewer(cef, object : ChromiumViewer.Host by model {
                    override fun onMessage(message: JsonObject) {
                        val type = message["type"]?.jsonPrimitive?.contentOrNull
                        if (type != "scroll") println("SMOKE message $type")
                        when (type) {
                            // الملف المطلوب وحده: README يُفتح أولاً حين يُختار المستودع
                            "rendered" -> if ((model.shownPath == path || phase == 5) && message["token"]?.jsonPrimitive?.intOrNull == v.token) v.run(PROBE)
                            "error" -> {
                                println("SMOKE error $message")
                                exitApplication()
                            }
                            "probe" -> if (phase == 0) {
                                println("SMOKE $message")
                                // كلمة من أول الملف (أربعة أحرف فأكثر) يُبحث عنها في المرحلة 2
                                word = message["text"]?.jsonPrimitive?.contentOrNull?.split(Regex("[^\\p{L}\\p{N}]+"))?.firstOrNull { it.length >= 4 }
                                phase = 1
                                thread {
                                    Thread.sleep(400)
                                    shot?.let { out -> window[0]?.let { w -> capture(w, out) } }
                                    SwingUtilities.invokeLater {
                                        model.toggleHistory()
                                        val fc = model.history.firstOrNull { it.commit.parents.isNotEmpty() }
                                        println("SMOKE history ${model.history.size}")
                                        if (fc == null) {
                                            // ملف في commit واحد: لا مقارنة، ويكفي رسمه
                                            code = 0
                                            exitApplication()
                                        } else {
                                            model.historyChanges(fc)
                                        }
                                    }
                                }
                            } else if (phase == 1) {
                                println("SMOKE diff $message")
                                code = 0
                                phase = 2
                                thread {
                                    Thread.sleep(400)
                                    shot?.let { out -> window[0]?.let { w -> capture(w, File(out.parentFile, out.nameWithoutExtension + "-diff." + out.extension)) } }
                                    val q = word
                                    if (q == null) {
                                        SwingUtilities.invokeLater { exitApplication() }
                                        return@thread
                                    }
                                    SwingUtilities.invokeLater {
                                        model.toggleHistory()
                                        model.searchMode = DesktopModel.SearchMode.TEXT
                                        model.query = q
                                    }
                                    // SearchBox يبحث بعد توقّف قصير عن الكتابة
                                    var waited = 0
                                    while ((model.textFound == null || model.searching) && waited < 20_000) {
                                        Thread.sleep(200)
                                        waited += 200
                                    }
                                    val hits = model.textFound?.hits.orEmpty()
                                    println("SMOKE search ${hits.size} lines in ${model.textFound?.files ?: 0} files")
                                    val hit = hits.firstOrNull { it.path == path }
                                    if (hit == null) {
                                        println("SMOKE search found nothing in $path")
                                        code = 1
                                        SwingUtilities.invokeLater { exitApplication() }
                                    } else {
                                        SwingUtilities.invokeLater {
                                            phase = 3
                                            model.openTextHit(hit)
                                        }
                                    }
                                }
                            } else if (phase == 2) {
                                // المقارنة رُسمت ثانيةً (تغيّر عرضها مع لوحة السجلّ) والبحث جارٍ
                                println("SMOKE diff $message")
                            } else if (phase == 3) {
                                phase = 4
                                // الملف مفتوح من سطر البحث: العارض بلّغ تطابقاته ('found') قبل رسالة الفحص أو معها
                                thread {
                                    Thread.sleep(600)
                                    println("SMOKE find {\"found\":${v.ui.found},\"index\":${v.ui.foundIndex},\"bar\":${v.ui.findOpen},\"line\":${(model.location as? io.github.ehabshweiki.docsreader.core.Location.File)?.line}}")
                                    shot?.let { out -> window[0]?.let { w -> capture(w, File(out.parentFile, out.nameWithoutExtension + "-find." + out.extension)) } }
                                    // التصدير: الصفحة كاملة من العارض، بطلب سطح المكتب بلا تفاصيل المستودع
                                    val html = runCatching { runBlocking { v.export(model.exportRequest(details = false, layout = null)!!) } }
                                        .onFailure { println("SMOKE export failed: $it") }.getOrNull().orEmpty()
                                    val name = path.substringAfterLast('/')
                                    println("SMOKE export {\"bytes\":${html.toByteArray().size},\"html\":${html.trimStart().startsWith("<!DOCTYPE html", ignoreCase = true)},\"title\":${html.contains("<title>$name")}}")
                                    // ملف محلي بجانبه بنصه نفسه: يُضاف إلى المجلد المفتوح ويُفتح من الملفات المحلية
                                    val text = runCatching { model.readLocal(model.selectedId!!, path) }.getOrNull()
                                    if (text == null) {
                                        println("SMOKE local: cannot read $path")
                                        code = 1
                                        SwingUtilities.invokeLater { exitApplication() }
                                        return@thread
                                    }
                                    val copy = File(temp, "outside/smoke-local." + name.substringAfterLast('.', "md")).apply { parentFile.mkdirs(); writeBytes(text) }
                                    runBlocking(Dispatchers.Main) {
                                        phase = 5
                                        model.goTo(path.substringBeforeLast('/', ""))
                                        model.addLocal(listOf(copy))
                                    }
                                }
                            } else if (phase == 5) {
                                phase = 6
                                println("SMOKE local $message")
                                val loc = model.location as? io.github.ehabshweiki.docsreader.core.Location.File
                                thread {
                                    Thread.sleep(300)
                                    runBlocking(Dispatchers.Main) { model.setTreeMode(true) }
                                    val rows = model.tree?.rows(model.treeOpen).orEmpty()
                                    println("SMOKE tree {\"files\":${model.tree?.size ?: 0},\"rows\":${rows.size},\"local\":${rows.any { it.local && it.path == loc?.path }},\"shownLocal\":${loc?.local == true}}")
                                    Thread.sleep(400)
                                    shot?.let { out -> window[0]?.let { w -> capture(w, File(out.parentFile, out.nameWithoutExtension + "-local." + out.extension)) } }
                                    runBlocking(Dispatchers.Main) { model.setTreeMode(false) }
                                    SwingUtilities.invokeLater { exitApplication() }
                                }
                            }
                        }
                    }
                })
                v
            }
            Window(onCloseRequest = ::exitApplication, title = APP_TITLE, state = rememberWindowState(size = DpSize(1280.dp, 840.dp))) {
                window[0] = this.window
                DesktopApp(model, viewer)
                LaunchedEffect(Unit) {
                    model.add(source)
                    model.message?.let { println("SMOKE message-bar $it") }
                    println("SMOKE repos ${model.state.repos.map { it.name + "@" + it.branch }}")
                    delay(200)
                    model.goTo(path.substringBeforeLast('/', ""))
                    model.open(path)
                }
            }
        }
        Chromium.dispose()
        temp.deleteRecursively()
        return code
    }

    private fun capture(window: java.awt.Window, out: File) {
        val r = Rectangle(window.locationOnScreen, window.size)
        out.absoluteFile.parentFile?.mkdirs()
        ImageIO.write(Robot().createScreenCapture(r), "png", out)
        println("SMOKE screenshot ${out.absolutePath}")
    }
}
