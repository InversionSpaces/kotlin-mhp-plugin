import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.buildconfig)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.jmh)
    `java-test-fixtures`
    `maven-publish`
}

group = "org.jetbrains.kotlin.mhp"
version = property("mhpVersion") as String

buildConfig {
    packageName("org.jetbrains.kotlin.mhp")
    buildConfigField("String", "MHP_PLUGIN_VERSION", "\"${project.version}\"")
}

publishing {
    publications {
        create<MavenPublication>("plugin") {
            from(components["java"])
            artifactId = "mhp-plugin"
            suppressPomMetadataWarningsFor("testFixturesApiElements")
            suppressPomMetadataWarningsFor("testFixturesRuntimeElements")
        }
    }
    repositories {
        mavenLocal()
    }
}

repositories {
    mavenCentral()
}

ktlint {
    version.set("1.7.1")
    enableExperimentalRules.set(true)
    ignoreFailures.set(false)
    verbose.set(true)
    filter {
        exclude("**/generated/**")
    }
}

val testArtifacts: Configuration by configurations.creating

dependencies {
    compileOnly(libs.kotlin.compiler)
    compileOnly(libs.kotlin.stdlib)

    // Test fixtures (shared test infrastructure)
    testFixturesApi(libs.kotlin.compiler)
    testFixturesApi(libs.kotlin.test.junit5)
    testFixturesApi(libs.kotlin.test.framework)

    // Test implementation
    testImplementation(testFixtures(project))
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.kotlin.compiler)
    testImplementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.serialization.json)

    // Runtime libraries needed by test framework
    testRuntimeOnly(libs.kotlin.reflect)
    testRuntimeOnly(libs.kotlin.script.runtime)
    testRuntimeOnly(libs.kotlin.annotations.jvm)

    // Test artifacts for system properties
    testArtifacts(libs.kotlin.stdlib)
    testArtifacts(libs.kotlin.stdlib.jdk8)
    testArtifacts(libs.kotlin.reflect)
    testArtifacts(libs.kotlin.test)
    testArtifacts(libs.kotlin.script.runtime)
    testArtifacts(libs.kotlin.annotations.jvm)

    // JMH benchmark dependencies
    jmh(libs.jmh.core)
    jmh(libs.jmh.generator.annprocess)
    jmh(libs.kotlin.compiler)
    jmh(libs.kotlinx.coroutines.core)
}

fun Project.optInTo(annotationFqName: String) {
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        compilerOptions.optIn.add(annotationFqName)
    }
}

optInTo("org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi")

val compileKotlin: KotlinCompile by tasks
compileKotlin.compilerOptions {
    freeCompilerArgs.set(listOf("-Xcontext-parameters"))
}

val compileTestFixturesKotlin: KotlinCompile by tasks
compileTestFixturesKotlin.compilerOptions {
    freeCompilerArgs.set(listOf("-Xcontext-parameters"))
}

val compileJmhKotlin: KotlinCompile by tasks
compileJmhKotlin.compilerOptions {
    freeCompilerArgs.set(listOf("-Xcontext-parameters"))
}

fun Test.setLibraryProperty(
    propName: String,
    jarName: String,
) {
    val path =
        testArtifacts.files
            .find { """$jarName-\d.*""".toRegex().matches(it.name) }
            ?.absolutePath
            ?: return
    systemProperty(propName, path)
}

fun Test.configureTestFramework() {
    useJUnitPlatform()
    workingDir = rootDir

    // Properties required to run the internal test framework
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-stdlib", "kotlin-stdlib")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-stdlib-jdk8", "kotlin-stdlib-jdk8")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-reflect", "kotlin-reflect")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-test", "kotlin-test")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-script-runtime", "kotlin-script-runtime")
    setLibraryProperty("org.jetbrains.kotlin.test.kotlin-annotations-jvm", "kotlin-annotations-jvm")

    systemProperty("idea.ignore.disabled.plugins", "true")
    systemProperty("idea.home.path", rootDir)
}

tasks.test {
    configureTestFramework()
}

tasks.register<Test>("updateTestData") {
    description = "Runs tests and overwrites expected test data files with actual output"
    group = "verification"

    configureTestFramework()
    classpath = tasks.test.get().classpath
    testClassesDirs = tasks.test.get().testClassesDirs
    systemProperty("kotlin.test.update.test.data", "true")
    failFast = false
}

kotlin {
    jvmToolchain(21)
}

val asyncProfilerLib = providers
    .gradleProperty("asyncProfilerLib")
    .orElse(providers.environmentVariable("ASYNC_PROFILER_LIB"))
    .getOrNull()
val jmhReportDir = layout.buildDirectory.dir("reports/jmh")
val jmhIncludes = providers.gradleProperty("jmh.includes").orNull

jmh {
    jmhIncludes?.let { includes.add(it) }
    failOnError.set(true)
    fork.set(1)
    timeUnit.set("ms")
    profilers.add(
        "async:${
            asyncProfilerLib?.let { "libPath=$it;" }.orEmpty()
        }output=jfr;dir=${jmhReportDir.get().asFile}",
    )
}
