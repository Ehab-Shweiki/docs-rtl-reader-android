# JGit يشير إلى واجهات Java غير موجودة في أندرويد في مسارات لا يستخدمها التطبيق (JMX، GSS، توقيع GPG...)
-dontwarn javax.management.**
-dontwarn java.lang.management.**
-dontwarn org.ietf.jgss.**
-dontwarn org.slf4j.impl.**
-dontwarn java.lang.ProcessHandle
-dontwarn com.jcraft.jsch.**
-keep class org.eclipse.jgit.internal.JGitText { *; }
-keep class org.eclipse.jgit.** extends org.eclipse.jgit.nls.TranslationBundle { *; }
-keepclassmembers class org.eclipse.jgit.** extends org.eclipse.jgit.nls.TranslationBundle { public <fields>; }
# الخدمات التي يحمّلها JGit بالاسم
-keep class org.eclipse.jgit.transport.** { *; }
-keep class org.eclipse.jgit.lib.CoreConfig { *; }
-keep class org.eclipse.jgit.util.FS_POSIX { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class io.github.ehabshweiki.docsreader.core.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.ehabshweiki.docsreader.core.**$$serializer { *; }

# جسر JavaScript
-keepclassmembers class io.github.ehabshweiki.docsreader.web.** {
    @android.webkit.JavascriptInterface <methods>;
}
