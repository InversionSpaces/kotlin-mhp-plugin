# Kotlin MHP Compiler Plugin

A Kotlin K2 compiler plugin that performs static "May Happen in Parallel" (MHP) analysis on Kotlin code with coroutines.
It detects potential data races where the same variable may be accessed concurrently from parallel coroutines.

## Requirements

- **Kotlin** 2.3.0
- **JVM** 21
- **Gradle** 8.14+

## Installation

The plugin is not yet published to a remote repository. Install it to your local Maven repository:

```bash
git clone <this-repo>
cd kotlin-mhp-plugin
./gradlew publishToMavenLocal
```

This publishes two artifacts to `~/.m2/repository`:

| Artifact            | Group                      | Description                                                      |
|---------------------|----------------------------|------------------------------------------------------------------|
| `mhp-plugin`        | `org.jetbrains.kotlin.mhp` | The compiler plugin JAR                                          |
| `mhp-gradle-plugin` | `org.jetbrains.kotlin.mhp` | The Gradle plugin that wires the compiler plugin into your build |

## Applying the Plugin

### Gradle Plugin (Recommended)

Add the plugin to your project's `build.gradle.kts`:

```kotlin
plugins {
    kotlin("jvm") version "2.3.0"
    id("org.jetbrains.kotlin.mhp") version "1.5-SNAPSHOT"
}

repositories {
    mavenLocal()
    mavenCentral()
}
```

The Gradle plugin automatically attaches the compiler plugin to all Kotlin compilations in the project.

### Manual Compiler Flag

If you prefer not to use the Gradle plugin, you can pass the compiler plugin JAR directly:

```bash
kotlinc -Xplugin=path/to/mhp-plugin-1.5-SNAPSHOT.jar MyFile.kt
```

## Configuration

The Gradle plugin exposes an `mhp` extension block with a single optional property:

```kotlin
mhp {
    reportDirectory.set(layout.buildDirectory.dir("reports/mhp"))
}
```

| Property          | Type                | Description                                                                                                                                        |
|-------------------|---------------------|----------------------------------------------------------------------------------------------------------------------------------------------------|
| `reportDirectory` | `DirectoryProperty` | When set, the plugin writes JSON diagnostic reports to this directory. One file is created per compilation: `<targetName>-<compilationName>.json`. |

If `reportDirectory` is not set, the plugin still runs analysis and reports warnings through the standard Kotlin compiler diagnostic system but does not produce report files.

## Development

Run formatting before submitting changes and use `check` for linting and tests:

```bash
./gradlew ktlintFormat
./gradlew check
```

## Further Reading

- [Architecture](docs/architecture.md) — plugin architecture and data flow
- [MHP Analysis](docs/mhp-analysis.md) — detailed explanation of the analysis algorithm
