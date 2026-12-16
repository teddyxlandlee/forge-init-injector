package xland.gradle.fiij.v4

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import xland.gradle.fiij.v4.engine.StubClassGenSession
import javax.inject.Inject
import kotlin.io.path.createDirectories

abstract class GenerateStubClassesTask @Inject constructor(
    private val fsOperations: FileSystemOperations
): DefaultTask() {
    @get:Nested
    abstract val extension: Property<ForgeInitInjectorExtension>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        fsOperations.delete {
            it.delete(outputDir)
        }

        val config = extension.get()
        val destination = outputDir.get().asFile.toPath().createDirectories()
        StubClassGenSession(config, destination).use {
            it.run()
        }
    }
}