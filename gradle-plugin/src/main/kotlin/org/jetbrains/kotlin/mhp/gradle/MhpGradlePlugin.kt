package org.jetbrains.kotlin.mhp.gradle

import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerPluginSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.SubpluginArtifact
import org.jetbrains.kotlin.gradle.plugin.SubpluginOption

class MhpGradlePlugin : KotlinCompilerPluginSupportPlugin {
    override fun apply(target: Project) {
        target.extensions.create("mhp", MhpExtension::class.java)
    }

    override fun isApplicable(kotlinCompilation: KotlinCompilation<*>): Boolean = true

    override fun getCompilerPluginId(): String = "org.jetbrains.kotlin-mhp-plugin"

    override fun getPluginArtifact(): SubpluginArtifact =
        SubpluginArtifact(
            groupId = "org.jetbrains.kotlin.mhp",
            artifactId = "mhp-plugin",
            version = BuildConfig.MHP_PLUGIN_VERSION,
        )

    override fun applyToCompilation(kotlinCompilation: KotlinCompilation<*>): Provider<List<SubpluginOption>> {
        val project = kotlinCompilation.target.project
        val extension = project.extensions.getByType(MhpExtension::class.java)
        val targetName = kotlinCompilation.target.name
        val compilationName = kotlinCompilation.name

        return project.provider {
            val options = mutableListOf<SubpluginOption>()
            if (extension.reportDirectory.isPresent) {
                val reportFile =
                    extension.reportDirectory
                        .get()
                        .asFile
                        .resolve("$targetName-$compilationName.json")
                options.add(
                    SubpluginOption(
                        key = "reportFile",
                        value = reportFile.absolutePath,
                    ),
                )
            }
            options
        }
    }
}
