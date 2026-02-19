plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.buildconfig)
    `java-gradle-plugin`
    `maven-publish`
}

group = "org.jetbrains.kotlin.mhp"
version = property("mhpVersion") as String

buildConfig {
    packageName("org.jetbrains.kotlin.mhp.gradle")
    buildConfigField("String", "MHP_PLUGIN_VERSION", "\"${project.version}\"")
}

repositories {
    mavenCentral()
    mavenLocal()
}

dependencies {
    compileOnly(libs.kotlin.gradle.plugin.api)
}

gradlePlugin {
    plugins {
        create("mhp") {
            id = "org.jetbrains.kotlin.mhp"
            implementationClass = "org.jetbrains.kotlin.mhp.gradle.MhpGradlePlugin"
        }
    }
}

publishing {
    publications {
        create<MavenPublication>("gradlePlugin") {
            from(components["java"])
            artifactId = "mhp-gradle-plugin"
        }
    }
    repositories {
        mavenLocal()
    }
}

kotlin {
    jvmToolchain(21)
}
