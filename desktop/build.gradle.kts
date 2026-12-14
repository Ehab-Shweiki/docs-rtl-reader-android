import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// تطبيق سطح المكتب (المرحلة 5، ADR-0009): Compose Multiplatform فوق core نفسه، والعارض نفسه
// (web/) في Chromium مضمَّن عبر JCEF.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/** منصة ملفات Chromium الأصلية التي تُضمَّن في البناء: منصة الجهاز الذي يبني. */
val nativesPlatform: String = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = if (System.getProperty("os.arch").lowercase() in setOf("aarch64", "arm64")) "arm64" else "amd64"
    when {
        os.startsWith("windows") -> "windows-$arch"
        os.startsWith("mac") -> "macosx-$arch"
        else -> "linux-$arch"
    }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.jcefmaven)
    // ملفات Chromium داخل البناء: تُفكّ من مسار الأصناف عند أول تشغيل، فلا تنزيل من الشبكة
    runtimeOnly("me.friwi:jcef-natives-$nativesPlatform:${libs.versions.jcefNatives.get()}")
    runtimeOnly(libs.slf4j.nop)
    testImplementation(libs.junit)
}

// العارض المبني (web/ -> app/src/main/assets/web) موارد لتطبيق سطح المكتب تحت web/
val webResources = layout.buildDirectory.dir("web-resources")
val syncWeb by tasks.registering(Sync::class) {
    dependsOn(":app:buildWeb")
    from(rootProject.file("app/src/main/assets/web"))
    into(webResources.map { it.dir("web") })
}
sourceSets.main {
    resources.srcDir(webResources)
}
tasks.named("processResources") { dependsOn(syncWeb) }

/** ما تحتاجه JCEF من داخل AWT في Java 17 وما بعدها (حزم lwawt في ماك وحده). */
val jcefJvmArgs = listOf("--add-opens", "java.desktop/sun.awt=ALL-UNNAMED") +
    if (nativesPlatform.startsWith("macosx")) {
        listOf("--add-opens", "java.desktop/sun.lwawt=ALL-UNNAMED", "--add-opens", "java.desktop/sun.lwawt.macosx=ALL-UNNAMED")
    } else {
        emptyList()
    }

compose.desktop {
    application {
        mainClass = "io.github.ehabshweiki.docsreader.desktop.MainKt"
        jvmArgs += jcefJvmArgs
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            packageName = "DocsRtlReader"
            packageVersion = rootProject.file("app/build.gradle.kts").readLines()
                .first { "versionName" in it }.substringAfter('"').substringBefore('"')
            description = "Docs RTL Reader"
            vendor = "Ehab Shweiki"
            // كل وحدات Java: JGit (TLS، JMX) و JCEF؛ تُقلَّص في خطوة الحزمة (P5.6)
            includeAllModules = true
            windows {
                menu = true
                shortcut = true
                perUserInstall = true
                dirChooser = true
                menuGroup = "Docs RTL Reader"
                // ثابت لكل الإصدارات: به يعرف مثبّت ويندوز أن الإصدار الجديد تحديث للقديم
                upgradeUuid = "6f3f0b0e-4e7a-4d61-9a0f-6c7f3c1d2a51"
            }
        }
    }
}

// فحص آلي: يفتح الملف في العارض ويكتب ما أبلغ به العارض (وصورة النافذة إن طُلبت) ثم يخرج.
//   ./gradlew :desktop:smoke -Pargs="<git-dir-or-url> <path> [out.png]"
tasks.register<JavaExec>("smoke") {
    group = "verification"
    description = "Opens a file of a repository in the desktop viewer, reports what it drew, and exits"
    dependsOn("classes")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("io.github.ehabshweiki.docsreader.desktop.MainKt")
    jvmArgs(jcefJvmArgs + listOf("-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8"))
    // شاشة لينكس الوهمية (Xvfb) بلا OpenGL: رسم Compose بالمعالج مباشرة بدل محاولة فاشلة أولاً
    if (nativesPlatform.startsWith("linux")) systemProperty("skiko.renderApi", "SOFTWARE")
    args(listOf("--smoke") + (project.findProperty("args") as String? ?: "").split(' ').filter { it.isNotBlank() })
}
