package xland.gradle.fiij.v4

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.bundling.Jar

private const val TASK_NAME = "generateStubForgeInitInjectorClasses"
val pluginVersion : String get() = ForgeInitInjectorPlugin::class.java.`package`.specificationVersion

open class ForgeInitInjectorPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val ext = project.extensions.create("forgeInitInjector", ForgeInitInjectorExtension::class.java)
        val outputDir = project.layout.buildDirectory.dir("forge-init-injector/v4")

        val genTask = project.tasks.register(TASK_NAME, GenerateStubClassesTask::class.java) { task ->
            task.extension.set(ext)
            task.outputDir.convention(outputDir)
        }

        project.pluginManager.withPlugin("java") {
            project.tasks.named("processResources", Copy::class.java).configure { task ->
                task.from(genTask.flatMap { it.outputDir })
            }

            project.tasks.named("jar", Jar::class.java).configure { task ->
                task.manifest { m ->
                    m.attributes(mapOf("ForgeInitInjector" to pluginVersion))
                }
            }
        }
    }
}

