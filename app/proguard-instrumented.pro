# يُضاف فقط مع -PtestBuildType=release: مكتبات يحتاجها مشغّل الاختبار وقد يحذفها R8 من التطبيق
-keep class androidx.tracing.** { *; }
-keep class androidx.test.** { *; }
-keep class kotlin.** { *; }
-keep class io.github.ehabshweiki.docsreader.core.** { *; }
# JGit نفسها تبقى خاضعة لـ R8 كما في النسخة المنشورة

# الأصناف التي تختبرها اختبارات الجهاز مباشرة: R8 يحذف منها ما لا يستعمله التطبيق نفسه
-keep class io.github.ehabshweiki.docsreader.data.TokenStore { *; }
