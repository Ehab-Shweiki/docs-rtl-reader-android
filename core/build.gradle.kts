plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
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

dependencies {
    api(libs.jgit)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testRuntimeOnly(libs.slf4j.nop)
}

// خادم GitHub الوهمي للاختبار اليدوي على المحاكي (docs/testing/README.md):
//   ./gradlew :core:fakeGitHub --args="--port 8099 --repos /path --user <token>=octo --private team/handbook"
tasks.register<JavaExec>("fakeGitHub") {
    group = "verification"
    description = "Runs the fake GitHub server used by the tests, for a device or an emulator"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("io.github.ehabshweiki.docsreader.core.FakeGitHub")
}

// يكتب مسار الأصناف في ملف، لتشغيل الخادم بـ java مباشرة دون إبقاء Gradle في الذاكرة
tasks.register("fakeGitHubClasspath") {
    dependsOn("testClasses")
    val out = layout.buildDirectory.file("fake-github.classpath")
    val cp = sourceSets["test"].runtimeClasspath
    outputs.file(out)
    doLast { out.get().asFile.writeText(cp.asPath) }
}
