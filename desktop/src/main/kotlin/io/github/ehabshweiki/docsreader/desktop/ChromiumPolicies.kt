package io.github.ehabshweiki.docsreader.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.io.File

/**
 * سياسات Chrome لـ Chromium المضمَّن (P5.6): لا دخول إلى Google في المتصفح، ولا محرّك بحث، ولا «وضع
 * الذكاء الاصطناعي»، ولا اتصال مسبق تنبّؤاً. أما قائمة حسابات Google وسؤال أهلية ذلك الوضع فتوجّههما
 * خيارات في [Chromium.SWITCHES] إلى أسماء محجوزة لا يجيب عنها أحد، إذ لا تمنعهما السياسات في كل نظام
 * (تقرير P5.6). Chromium يقرأ السياسات من حيث يدلّه `chrome_policy_id`، وهو مكان خاص بالتطبيق لا سياسات
 * Chrome المثبّت على الجهاز، فلا تمسّ متصفح المستخدم:
 *  - ويندوز: مفتاح في سجلّ المستخدم الحالي [WINDOWS_KEY] (لا يحتاج صلاحيات المدير).
 *  - لينكس: مجلد فيه ملف JSON تحت `managed`، داخل مجلد بيانات التطبيق.
 *  - ماك: معرّف حزمة، لا يُضبط هنا (ليس هدفاً).
 */
object ChromiumPolicies {
    /** مفتاح السياسات في سجلّ ويندوز، تحت HKEY_CURRENT_USER؛ باسمه القديم كمجلد البيانات (ADR-0011). */
    const val WINDOWS_KEY = "Software\\DocsRtlReader\\ChromiumPolicies"

    /** اسم ملف السياسات داخل `managed/` في لينكس. */
    const val FILE_NAME = "docs-rtl-reader.json"

    /**
     * السياسات وقيمها (https://chromeenterprise.google/policies/). القيمة المنطقية تُكتب في سجلّ
     * ويندوز رقماً (0 أو 1) كما يقرؤها Chrome هناك.
     */
    val VALUES: Map<String, Any> = linkedMapOf(
        // لا دخول إلى Google في المتصفح
        "BrowserSignin" to 0,
        // لا محرّك بحث افتراضي: أوقف في لينكس سؤال www.google.com عن أهلية «وضع الذكاء الاصطناعي»
        // (async/folae)، فالعارض لا يبحث في الويب أصلاً، وقائمته بالزر الأيمن «نسخ» وحده. وفي ويندوز سأل
        // Chromium مع ذلك، فيوجّه `--google-base-url` ذلك السؤال إلى اسم محجوز ([Chromium.SWITCHES])
        "DefaultSearchProviderEnabled" to false,
        // «وضع الذكاء الاصطناعي» نفسه معطّل؛ وحده لم يوقف السؤال عن أهليته
        "AIModeSettings" to 1,
        // لا تنبّؤ بالشبكة: لا اتصال مسبق بـ www.google.com عند البدء (2: أبداً)
        "NetworkPredictionOptions" to 2,
    )

    /** التفضيل الذي تضبطه كل سياسة في Chromium: به يُعرف ما طبّقه منها (الفحص الآلي). */
    val PREFS: Map<String, String> = linkedMapOf(
        "BrowserSignin" to "signin.allowed",
        "DefaultSearchProviderEnabled" to "default_search_provider_data.template_url_data",
        "AIModeSettings" to "omnibox.ai_mode_settings",
        "NetworkPredictionOptions" to "net.network_prediction_options",
    )

    /** نص ملف السياسات (JSON) كما يقرؤه Chromium في لينكس. */
    fun json(values: Map<String, Any> = VALUES): String =
        values.entries.joinToString(",\n", "{\n", "\n}\n") { (k, v) ->
            "  \"$k\": " + when (v) {
                is String -> "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
                else -> v.toString()
            }
        }

    /** قيمة السياسة في سجلّ ويندوز: الأرقام كما هي، والمنطقية 0 أو 1. */
    fun registryValue(v: Any): Any = when (v) {
        is Boolean -> if (v) 1 else 0
        else -> v
    }

    /** مجلد السياسات في لينكس. */
    fun linuxDir(base: File): File = File(base, "chromium-policies")

    /**
     * يكتب السياسات حيث يقرؤها Chromium في هذا النظام ويعيد ما يوضع في `chrome_policy_id`، أو null حين
     * لا تُضبط (ماك) أو تفشل الكتابة: حينها يعمل Chromium كما كان، بطلبيه إلى Google.
     * [registry]: كاتب سجلّ ويندوز، يُستبدل في الاختبارات.
     */
    fun install(
        osName: String,
        base: File,
        registry: (String, Map<String, Any>) -> Unit = ::writeRegistry,
    ): String? = runCatching {
        val os = osName.lowercase()
        when {
            os.startsWith("windows") -> {
                registry(WINDOWS_KEY, VALUES.mapValues { registryValue(it.value) })
                WINDOWS_KEY
            }
            os.startsWith("mac") -> null
            else -> {
                val dir = linuxDir(base)
                val file = File(dir, "managed/$FILE_NAME")
                val text = json()
                if (!file.isFile || file.readText() != text) {
                    file.parentFile.mkdirs()
                    val tmp = File(file.parentFile, "$FILE_NAME.tmp")
                    tmp.writeText(text)
                    if (!tmp.renameTo(file)) {
                        file.delete()
                        tmp.renameTo(file)
                    }
                }
                dir.absolutePath
            }
        }
    }.getOrNull()

    /** يكتب القيم في HKEY_CURRENT_USER\[key] بأنواعها: الرقم DWORD والنص سلسلة. */
    private fun writeRegistry(key: String, values: Map<String, Any>) {
        val root = WinReg.HKEY_CURRENT_USER
        if (!Advapi32Util.registryKeyExists(root, key)) Advapi32Util.registryCreateKey(root, key)
        for ((name, v) in values) {
            when (v) {
                is Int -> Advapi32Util.registrySetIntValue(root, key, name, v)
                else -> Advapi32Util.registrySetStringValue(root, key, name, v.toString())
            }
        }
    }
}
