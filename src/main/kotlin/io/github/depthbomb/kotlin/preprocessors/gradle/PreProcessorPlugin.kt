package io.github.depthbomb.kotlin.preprocessors.gradle

import io.github.depthbomb.kotlin.preprocessors.codegen.DEFAULT_DEFINITIONS_OBJECT_NAME
import io.github.depthbomb.kotlin.preprocessors.codegen.generateDefinitionsFile
import org.gradle.api.*
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.SourceDirectorySet
import org.gradle.api.provider.*
import org.gradle.api.tasks.*
import org.gradle.plugins.ide.idea.IdeaPlugin
import org.gradle.plugins.ide.idea.model.IdeaModel
import org.jetbrains.gradle.ext.*
import java.io.File
import javax.inject.Inject

/**
 * Gradle task that generates Kotlin constant definitions from configured [PreProcessorPluginExtension] values.
 *
 * The task is registered as `generateKotlinDefinitions` by [PreProcessorPlugin]. After generating successfully, it
 * replaces [outputDirectory] so stale generated sources from removed or renamed definitions do not remain. The
 * generated file is written to [outputDirectory] using [definitionsObjectName], or
 * [DEFAULT_DEFINITIONS_OBJECT_NAME] when the name is unset or blank.
 */
@CacheableTask
public abstract class GenerateDefinitionsTask @Inject constructor() : DefaultTask() {

    /** Shared constant values, including values supplied lazily by Gradle providers. */
    @get:Input
    public abstract val definitions: MapProperty<String, Any>

    /**
     * Optional simple name for the generated Kotlin `object`.
     *
     * When unset or blank, [DEFAULT_DEFINITIONS_OBJECT_NAME] is used. Non-blank values must be valid Kotlin
     * identifiers.
     */
    @get:Input
    @get:Optional
    public abstract val definitionsObjectName: Property<String>

    /** Package for the generated Kotlin `object`, as a dot-separated sequence of Kotlin identifiers. */
    @get:Input
    public abstract val definitionsPackage: Property<String>

    /**
     * Directory where the generated Kotlin source file is written.
     *
     * The directory is cleared before generation.
     */
    @get:OutputDirectory
    public abstract val outputDirectory: DirectoryProperty

    init {
        group = "kotlin definitions"
        description = "Generates Kotlin compile-time definition constants."
    }

    /** Merges configured values and replaces [outputDirectory] after the generated source is ready. */
    @TaskAction
    public fun generate() {
        val outDir = outputDirectory.asFile.get()
        val effectiveDefinitions = definitions.getOrElse(emptyMap())

        val name = definitionsObjectName.orNull?.takeIf { it.isNotBlank() } ?: DEFAULT_DEFINITIONS_OBJECT_NAME
        val stagingDir = temporaryDir.resolve("generated-definitions")
        stagingDir.deleteRecursively()
        generateDefinitionsFile(
            outputDirectory = stagingDir,
            definitions = effectiveDefinitions,
            definitionsObjectName = name,
            definitionsPackage = definitionsPackage.get(),
        )
        replaceOutputDirectory(stagingDir, outDir, temporaryDir.resolve("previous-definitions"))
    }
}

private fun replaceOutputDirectory(stagingDirectory: File, outputDirectory: File, backupDirectory: File) {
    if (backupDirectory.exists()) backupDirectory.deleteRecursively()
    val outputParent = outputDirectory.parentFile
    check(outputParent == null || outputParent.exists() || outputParent.mkdirs()) {
        "Could not create output directory '${outputParent?.path}'"
    }
    val hadPreviousOutput = outputDirectory.exists()
    if (hadPreviousOutput) {
        check(outputDirectory.renameTo(backupDirectory)) {
            "Could not move previous definitions from '$outputDirectory'"
        }
    }

    try {
        check(stagingDirectory.renameTo(outputDirectory)) {
            "Could not move generated definitions into '$outputDirectory'"
        }
    } catch (failure: Throwable) {
        if (hadPreviousOutput && backupDirectory.exists() && !backupDirectory.renameTo(outputDirectory)) {
            failure.addSuppressed(GradleException("Could not restore previous definitions to '$outputDirectory'"))
        }
        throw failure
    }

    if (hadPreviousOutput) backupDirectory.deleteRecursively()
}

private fun resolveEffectiveDefinitions(
    extension: PreProcessorPluginExtension,
    sourceSet: PreProcessorSourceSet,
): Map<String, Any> {
    val selectedProfile = extension.activeProfile.orNull?.takeIf { it.isNotBlank() }
    val registeredProfiles = extension.profileNames.getOrElse(emptySet())
    if (selectedProfile != null) {
        require(selectedProfile in registeredProfiles) {
            "No Kotlin definitions profile named '$selectedProfile' is registered. " +
                    "Registered profiles: ${registeredProfiles.sorted().joinToString().ifEmpty { "<none>" }}"
        }
    }

    val effectiveDefinitions = LinkedHashMap<String, Any>()
    fun applyDefinitions(spec: PreProcessorDefinitionSpec) {
        for (name in spec.definitionNames.getOrElse(emptySet())) {
            effectiveDefinitions[name] = spec.definitionValues.getValue(name)
        }
    }

    applyDefinitions(extension)
    if (selectedProfile != null) {
        applyDefinitions(extension.profiles.getValue(selectedProfile))
    }
    applyDefinitions(sourceSet)

    return effectiveDefinitions.mapValues { (_, value) -> if (value is Provider<*>) value.get() else value }
}

/**
 * Gradle plugin that generates Kotlin `const val` definitions from build-script values.
 *
 * Applying the plugin registers the `kotlinDefinitions` extension and the `generateKotlinDefinitions` task. Its output
 * is added to Kotlin/JVM `main` or Kotlin Multiplatform `commonMain`; additional configured source sets receive their
 * own generation tasks and output directories. Generated source directories carry their task dependencies, and
 * IntelliJ IDEA project sync is configured when the IDEA plugins are available.
 *
 * Compatible with modern Gradle (9.x) and Kotlin 2.x. Kotlin 1.x is not supported.
 */
public class PreProcessorPlugin : Plugin<Project> {
    /**
     * Applies the plugin to [project], registering the `kotlinDefinitions` extension and generation task.
     *
     * Generated definitions are added to Kotlin/JVM `main` or Kotlin Multiplatform `commonMain` when the corresponding
     * Kotlin plugin is applied. Configured source sets receive separate generation tasks. IntelliJ integration is
     * applied to the root project and to this project when possible.
     *
     * @param project project the plugin is applied to.
     */
    override fun apply(project: Project) {
        // IntelliJ integration is optional but useful; apply to root too so task triggers are registered once.
        project.rootProject.pluginManager.apply(IdeaPlugin::class.java)
        project.rootProject.pluginManager.apply(IdeaExtPlugin::class.java)
        if (project != project.rootProject) {
            project.pluginManager.apply(IdeaPlugin::class.java)
            project.pluginManager.apply(IdeaExtPlugin::class.java)
        }

        val extension = project.extensions.create(
            "kotlinDefinitions",
            PreProcessorPluginExtension::class.java,
        )

        val mainDefinitions = extension.sourceSets.getByName("main")
        val generationTask = registerGenerationTask(project, extension, mainDefinitions, "main")
        val mainOutputDir = generatedSourceDirectory(project, "main")

        extension.sourceSets.configureEach { sourceSet ->
            if (sourceSet.name == "main" || sourceSet.name == "commonMain") return@configureEach

            val task = registerGenerationTask(project, extension, sourceSet, sourceSet.name)
            project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
                attachGeneratedSources(project, sourceSet.name, task)
            }
            project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
                attachGeneratedSources(project, sourceSet.name, task)
            }
            configureIdea(project, task, generatedSourceDirectory(project, sourceSet.name))
        }

        // Wire into Kotlin source sets when the matching Kotlin plugin is available.
        project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
            attachGeneratedSources(project, "main", generationTask)
        }

        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val commonMain = extension.sourceSets.maybeCreate("commonMain")
            val commonMainOutput = generatedSourceDirectory(project, "commonMain")
            commonMain.onComputedDefinition = {
                markTaskIncompatibleWithConfigurationCache(generationTask)
            }
            generationTask.configure { task ->
                configureGenerationTask(task, extension, commonMain, commonMainOutput, project.providers)
            }
            attachGeneratedSources(project, "commonMain", generationTask)
            configureIdea(project, generationTask, commonMainOutput)
        }

        configureIdea(project, generationTask, mainOutputDir)
    }

    private fun registerGenerationTask(
        project: Project,
        extension: PreProcessorPluginExtension,
        sourceSet: PreProcessorSourceSet,
        sourceSetName: String,
    ): TaskProvider<GenerateDefinitionsTask> {
        val taskName = if (sourceSetName == "main") {
            "generateKotlinDefinitions"
        } else {
            "generateKotlinDefinitionsFor${sourceSetName.replaceFirstChar { it.uppercase() }}"
        }
        val outputDirectory = generatedSourceDirectory(project, sourceSetName)
        val generationTask = project.tasks.register(taskName, GenerateDefinitionsTask::class.java) { task ->
            configureGenerationTask(task, extension, sourceSet, outputDirectory, project.providers)
        }
        extension.computedDefinitionActions.add {
            markTaskIncompatibleWithConfigurationCache(generationTask)
        }
        sourceSet.onComputedDefinition = {
            markTaskIncompatibleWithConfigurationCache(generationTask)
        }
        return generationTask
    }

    private fun markTaskIncompatibleWithConfigurationCache(task: TaskProvider<GenerateDefinitionsTask>) {
        task.configure { generationTask ->
            generationTask.notCompatibleWithConfigurationCache(
                "Definition lambdas are evaluated for each build and may change between builds",
            )
        }
    }

    private fun configureGenerationTask(
        task: GenerateDefinitionsTask,
        extension: PreProcessorPluginExtension,
        sourceSet: PreProcessorSourceSet,
        outputDirectory: Provider<org.gradle.api.file.Directory>,
        providerFactory: ProviderFactory,
    ) {
        task.definitions.set(providerFactory.provider { resolveEffectiveDefinitions(extension, sourceSet) })
        task.definitionsObjectName.set(sourceSet.definitionsObjectName.orElse(extension.definitionsObjectName))
        task.definitionsPackage.set(sourceSet.definitionsPackage.orElse(extension.definitionsPackage))
        task.outputDirectory.set(outputDirectory)
    }

    private fun generatedSourceDirectory(project: Project, sourceSetName: String) =
        project.layout.buildDirectory.dir("generated/sources/kotlinDefinitions/$sourceSetName/kotlin")

    private fun attachGeneratedSources(
        project: Project,
        sourceSetName: String,
        generationTask: TaskProvider<GenerateDefinitionsTask>,
    ) {
        val kotlinExtension = project.extensions.findByName("kotlin")
            ?: throw GradleException("The Kotlin plugin extension is not available for source set '$sourceSetName'")
        val sourceSets = kotlinExtension.javaClass.methods
            .firstOrNull { it.name == "getSourceSets" && it.parameterCount == 0 }
            ?.invoke(kotlinExtension) as? NamedDomainObjectCollection<*>
            ?: throw GradleException("The Kotlin plugin does not expose a source-set container")
        val sourceSet = sourceSets.findByName(sourceSetName)
            ?: throw GradleException("Kotlin source set '$sourceSetName' does not exist")
        val kotlinSources = sourceSet.javaClass.methods
            .firstOrNull { it.name == "getKotlin" && it.parameterCount == 0 }
            ?.invoke(sourceSet) as? SourceDirectorySet
            ?: throw GradleException("Kotlin source set '$sourceSetName' does not expose Kotlin sources")
        kotlinSources.srcDir(generationTask)
    }

    private fun configureIdea(
        project: Project,
        generationTask: TaskProvider<GenerateDefinitionsTask>,
        outputDir: Provider<org.gradle.api.file.Directory>,
    ) {
        val ideaModel = project.extensions.findByType(IdeaModel::class.java)
        if (ideaModel != null) {
            val generatedDir = outputDir.get().asFile
            ideaModel.module?.generatedSourceDirs?.add(generatedDir)
        }

        val rootIdea = project.rootProject.extensions.findByType(IdeaModel::class.java) ?: return
        if (runCatching {
                // idea-ext adds `settings { taskTriggers { ... } }` to the IDEA project model.
                rootIdea.project?.settings {
                    taskTriggers {
                        afterSync(generationTask)
                    }
                }
            }.isFailure) {
            return
        }
    }
}

/**
 * Deprecated alias for [GenerateDefinitionsTask], kept for source and binary compatibility with earlier plugin
 * code.
 *
 * Use [GenerateDefinitionsTask] instead.
 */
@Deprecated(
    message = "Renamed to GenerateDefinitionsTask.",
    replaceWith = ReplaceWith("GenerateDefinitionsTask"),
)
public typealias GenerateDefinitions = GenerateDefinitionsTask
