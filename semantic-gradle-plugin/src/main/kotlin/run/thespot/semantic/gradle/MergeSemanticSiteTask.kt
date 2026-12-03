package run.thespot.semantic.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

/**
 * Overlays generated semantic site files (`index.html`, nested route `index.html` files,
 * `sitemap.xml`, `robots.txt`) onto the Wasm distribution directory without deleting existing
 * webpack outputs (`.js`, `.wasm`).
 *
 * Uses [FileSystemOperations.copy] with [destinationDirectory] marked `@Internal` instead of a
 * `Copy` task's exclusive `@OutputDirectory`, so Gradle never purges pre-existing Wasm bundle
 * files in the shared distribution folder.
 */
abstract class MergeSemanticSiteTask @Inject constructor(
    private val fileSystemOperations: FileSystemOperations,
) : DefaultTask() {
    /** Directory containing the generated static semantic site. */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceDirectory: DirectoryProperty

    /** Destination Wasm distribution directory into which files are overlaid. */
    @get:Internal
    abstract val destinationDirectory: DirectoryProperty

    @TaskAction
    fun merge() {
        val destination = destinationDirectory.get().asFile
        destination.mkdirs()
        fileSystemOperations.copy { spec ->
            spec.from(sourceDirectory)
            spec.into(destination)
        }
    }
}
