package io.github.ehabshweiki.docsreader.core

import kotlinx.serialization.json.Json
import java.io.File

/** حفظ حالة التطبيق في ملف JSON واحد، بكتابة ذرّية (ملف مؤقت ثم إعادة تسمية). */
class StateStore(private val file: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        classDiscriminator = "type"
    }

    fun load(): AppState = try {
        if (file.exists()) json.decodeFromString(AppState.serializer(), file.readText()) else AppState()
    } catch (_: Exception) {
        // ملف تالف: نحتفظ بنسخة منه ونبدأ من جديد بدل أن يتعطل التطبيق
        file.copyTo(File(file.parentFile, file.name + ".broken"), overwrite = true)
        AppState()
    }

    @Synchronized
    fun save(state: AppState) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(AppState.serializer(), state))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
