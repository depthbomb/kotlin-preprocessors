package io.github.depthbomb.kotlin.preprocessors.gradle

import io.github.depthbomb.kotlin.preprocessors.codegen.DEFAULT_DEFINITIONS_OBJECT_NAME
import io.github.depthbomb.kotlin.preprocessors.codegen.DEFINITIONS_PACKAGE
import io.github.depthbomb.kotlin.preprocessors.codegen.generateDefinitionsFile
import org.gradle.api.*
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.plugins.ide.idea.IdeaPlugin
import org.gradle.plugins.ide.idea.model.IdeaModel
import org.jetbrains.gradle.ext.*
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import javax.inject.Inject

/**
 * DSL for defining compile-time constants that will be generated as a Kotlin `object`.
 *
 * Access this extension through `kotlinDefinitions`, registered by [PreProcessorPlugin]. The generated object is
 * emitted into [definitionsPackage] and added to the main Kotlin source set so it can be referenced like regular
 * source.
 *
 * @param objects Gradle object factory used to create the lazy extension properties.
 */
public abstract class PreProcessorPluginExtension @Inject constructor(objects: ObjectFactory) {
    /** Mutable backing map exposed as a task input. */
    internal val definitions: MapProperty<String, Any> =
        objects.mapProperty(String::class.java, Any::class.java).convention(emptyMap())

    /**
     * Name of the generated Kotlin `object`.
     *
     * Defaults to [DEFAULT_DEFINITIONS_OBJECT_NAME]. The configured name must be a valid Kotlin identifier; a blank
     * value is treated as unset by [GenerateDefinitionsTask] and falls back to the default.
     */
    public val definitionsObjectName: Property<String> =
        objects.property(String::class.java).convention(DEFAULT_DEFINITIONS_OBJECT_NAME)

    /** Package for the generated Kotlin `object`. Defaults to [DEFINITIONS_PACKAGE]. */
    public val definitionsPackage: Property<String> =
        objects.property(String::class.java).convention(DEFINITIONS_PACKAGE)

    /**
     * Defines a boolean constant with value `true`.
     *
     * Useful for feature flags (for example `define("DEBUG")`). The name is validated when [GenerateDefinitionsTask]
     * runs; invalid identifiers fail the generation task.
     *
     * @param name property name to generate. Must be a valid Kotlin identifier.
     */
    public fun define(name: String) {
        definitions.put(name, true)
    }

    /**
     * Defines a constant with an explicit value.
     *
     * Supported value types: `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double`, `String`.
     * Reusing an existing name replaces its previous value. The name and value type are validated when
     * [GenerateDefinitionsTask] runs.
     *
     * @param name property name to generate. Must be a valid Kotlin identifier.
     * @param value compile-time constant value to assign to the generated property.
     */
    public fun define(name: String, value: Any) {
        definitions.put(name, value)
    }

    /**
     * Defines multiple constants at once.
     *
     * Entries replace any existing definitions with the same names.
     *
     * @param values constants to define, keyed by generated property name.
     */
    public fun defineAll(values: Map<String, Any>) {
        definitions.putAll(values)
    }
}

/**
 * Gradle task that generates Kotlin constant definitions from configured [PreProcessorPluginExtension] values.
 *
 * The task is registered as `generateKotlinDefinitions` by [PreProcessorPlugin]. Before generating, it clears
 * [outputDirectory] so stale generated sources from removed or renamed definitions do not remain. The generated file
 * is written to [outputDirectory] using [definitionsObjectName], or [DEFAULT_DEFINITIONS_OBJECT_NAME] when the name is
 * unset or blank.
 */
@CacheableTask
public abstract class GenerateDefinitionsTask @Inject constructor() : DefaultTask() {

    /**
     * Map of generated property names to constant values.
     *
     * Values are validated during [generate]; only `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double`,
     * and `String` values are supported.
     */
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

    /**
     * Clears [outputDirectory] and writes the generated definitions source file.
     *
     * Called by Gradle as the task action.
     */
    @TaskAction
    public fun generate() {
        val outDir = outputDirectory.asFile.get()
        // Clean stale outputs so removed/renamed definitions don't linger.
        if (outDir.exists()) outDir.deleteRecursively()

        val name = definitionsObjectName.orNull?.takeIf { it.isNotBlank() } ?: DEFAULT_DEFINITIONS_OBJECT_NAME
        generateDefinitionsFile(
            outputDirectory = outDir,
            definitions = definitions.getOrElse(emptyMap()),
            definitionsObjectName = name,
            definitionsPackage = definitionsPackage.get(),
        )
    }
}

/**
 * Gradle plugin that generates Kotlin `const val` definitions from build-script values.
 *
 * Applying the plugin registers the `kotlinDefinitions` extension and the `generateKotlinDefinitions` task. The task
 * output is added to the `main` Kotlin/JVM source set, wired as a dependency of Kotlin compilation tasks, and
 * configured for IntelliJ IDEA project sync when the IDEA plugins are available.
 *
 * Compatible with modern Gradle (9.x) and Kotlin 2.x. Kotlin 1.x is not supported.
 */
public class PreProcessorPlugin : Plugin<Project> {
    /**
     * Applies the plugin to [project], registering the `kotlinDefinitions` extension and generation task.
     *
     * Generated definitions are added to the Kotlin/JVM `main` source set when the Kotlin JVM plugin is applied. All
     * Kotlin compilation tasks in the project depend on the generation task. IntelliJ integration is applied to the
     * root project and to this project when possible.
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

        val outputDir = project.layout.buildDirectory.dir("generated/sources/kotlinDefinitions/main/kotlin")

        val generationTask = project.tasks.register(
            "generateKotlinDefinitions",
            GenerateDefinitionsTask::class.java,
        ) {
            it.definitions.set(extension.definitions)
            it.definitionsObjectName.set(extension.definitionsObjectName)
            it.definitionsPackage.set(extension.definitionsPackage)
            it.outputDirectory.set(outputDir)
        }

        // Wire into the Kotlin JVM source set when available.
        project.pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
            val kotlinExt = project.extensions.getByType(KotlinJvmProjectExtension::class.java)
            val main = kotlinExt.sourceSets.getByName("main")
            main.kotlin.srcDir(generationTask)

            // Ensure any Kotlin compilation task depends on generation.
            project.tasks.withType(KotlinCompilationTask::class.java).configureEach {
                it.dependsOn(generationTask)
            }
        }

        configureIdea(project, generationTask, outputDir)
    }

    private fun configureIdea(
        project: Project,
        generationTask: TaskProvider<GenerateDefinitionsTask>,
        outputDir: org.gradle.api.provider.Provider<org.gradle.api.file.Directory>,
    ) {
        val ideaModel = project.extensions.findByType(IdeaModel::class.java)
        if (ideaModel != null) {
            val generatedDir = outputDir.get().asFile
            ideaModel.module?.generatedSourceDirs?.add(generatedDir)
        }

        val rootIdea = project.rootProject.extensions.findByType(IdeaModel::class.java) ?: return
        runCatching {
            // idea-ext adds `settings { taskTriggers { ... } }` to the IDEA project model.
            rootIdea.project?.settings {
                taskTriggers {
                    afterSync(generationTask)
                }
            }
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
