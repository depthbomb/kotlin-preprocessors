package io.github.depthbomb.kotlin.preprocessors.gradle

import io.github.depthbomb.kotlin.preprocessors.codegen.DEFAULT_DEFINITIONS_OBJECT_NAME
import io.github.depthbomb.kotlin.preprocessors.codegen.DEFINITIONS_PACKAGE
import org.gradle.api.Action
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.*
import javax.inject.Inject

/**
 * Base DSL for declaring generated Kotlin constant values.
 *
 * Values can be Kotlin compile-time constant types or Gradle [Provider] instances that resolve to one of those types.
 * Provider-backed values remain lazy until a generation task needs its input. Names and resolved values are validated
 * when that task runs.
 *
 * @param values Gradle-managed map holding the declarations.
 * @param providerFactory Gradle provider factory used to keep computed definitions lazy.
 * @param keyPrefix prefix used internally to namespace profile definitions.
 */
public open class PreProcessorDefinitionSpec internal constructor(
    private val values: MapProperty<String, Any>,
    private val providerFactory: ProviderFactory,
    private val keyPrefix: String = "",
) {
    internal var hasComputedDefinitions: Boolean = false
    internal var onComputedDefinition: () -> Unit = {}

    internal val definitions: MapProperty<String, Any>
        get() = values

    /**
     * Defines a boolean constant with value `true`.
     *
     * @param name generated property name; it must be a valid Kotlin identifier.
     */
    public fun define(name: String) {
        values.put(keyPrefix + name, true)
    }

    /**
     * Defines a constant from a literal value or a Gradle [Provider].
     *
     * Supported resolved types are `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double`, and `String`.
     * Provider values are resolved as generation-task inputs, so Gradle properties and other provider-backed values
     * participate in up-to-date checks and build caching.
     *
     * @param name generated property name; it must be a valid Kotlin identifier.
     * @param value constant value or a provider that resolves to a supported, non-null constant value.
     */
    public fun define(name: String, value: Any) {
        val key = keyPrefix + name
        if (value is Provider<*>) {
            define(name, value)
        } else {
            values.put(key, value)
        }
    }

    /**
     * Defines a constant from a Gradle [Provider].
     *
     * @param name generated property name; it must be a valid Kotlin identifier.
     * @param value provider that resolves to a supported, non-null constant value.
     */
    public fun define(name: String, value: Provider<*>) {
        val key = keyPrefix + name
        values.put(key, value)
    }

    /**
     * Defines a constant from a computation.
     *
     * The lambda is evaluated lazily when Gradle resolves the generation task's inputs. Its result must be a supported,
     * non-null Kotlin constant type: `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Char`, `Float`, `Double`, or `String`.
     * The computed value is tracked as a task input and emitted as a Kotlin `const val`. Tasks with computed definitions
     * are not compatible with the configuration cache because its provider results are reused between builds. Use the
     * [Provider] overload for values that can be represented as Gradle providers.
     *
     * @param name generated property name; it must be a valid Kotlin identifier.
     * @param value computation that returns a supported, non-null constant value.
     */
    public fun define(name: String, value: () -> Any) {
        hasComputedDefinitions = true
        onComputedDefinition()
        define(name, providerFactory.provider { value() })
    }

    /**
     * Defines multiple constants from a map of literals and/or Gradle providers.
     *
     * Values with names already present in this spec are replaced.
     *
     * @param values constants keyed by generated property name; each value must be supported directly or through a
     * Gradle provider.
     */
    public fun defineAll(values: Map<String, Any>) {
        for ([name, value] in values) define(name, value)
    }
}

/**
 * Configuration for one Kotlin source set's generated definitions.
 *
 * Source-set definitions are merged after the shared definitions and selected profile, so a value declared here
 * replaces a shared or profiled value with the same name. The object name and package inherit the top-level
 * [PreProcessorPluginExtension] settings unless explicitly set.
 *
 * @param name Kotlin source-set name, such as `test`, `commonMain`, or `jvmMain`.
 * @param objects Gradle object factory used to create managed properties.
 * @param providerFactory Gradle provider factory used to keep computed definitions lazy.
 */
public class PreProcessorSourceSet internal constructor(
    /** Kotlin source-set name this configuration applies to. */
    public val name: String,
    objects: ObjectFactory,
    providerFactory: ProviderFactory,
) : PreProcessorDefinitionSpec(
    objects.mapProperty(String::class.java, Any::class.java).convention(emptyMap()),
    providerFactory,
) {
    /**
     * Optional generated object name for this source set.
     *
     * When unset, [PreProcessorPluginExtension.definitionsObjectName] is used. The selected name must be a valid Kotlin
     * identifier.
     */
    public val definitionsObjectName: Property<String> = objects.property(String::class.java)

    /**
     * Optional package for this source set's generated object.
     *
     * When unset, [PreProcessorPluginExtension.definitionsPackage] is used. The selected package must be a
     * dot-separated sequence of valid Kotlin identifiers.
     */
    public val definitionsPackage: Property<String> = objects.property(String::class.java)
}

/**
 * Gradle extension for configuring Kotlin compile-time constant generation.
 *
 * The top-level declarations are shared by every generated source set. A selected profile overlays those declarations,
 * then source-set declarations overlay both. The default source set is `main` for Kotlin/JVM and `commonMain` for
 * Kotlin Multiplatform. Applying the plugin without either Kotlin plugin still registers the main generation task.
 *
 * @param objects Gradle object factory used to create managed extension properties and source-set configurations.
 * @param providerFactory Gradle provider factory used to keep computed definitions lazy.
 */
public abstract class PreProcessorPluginExtension @Inject constructor(
    objects: ObjectFactory,
    private val providerFactory: ProviderFactory,
) : PreProcessorDefinitionSpec(
    objects.mapProperty(String::class.java, Any::class.java).convention(emptyMap()),
    providerFactory,
) {

    /**
     * Default name for generated Kotlin objects.
     *
     * Defaults to [DEFAULT_DEFINITIONS_OBJECT_NAME]. A source-set-specific name can override this value.
     */
    public val definitionsObjectName: Property<String> =
        objects.property(String::class.java).convention(DEFAULT_DEFINITIONS_OBJECT_NAME)

    /**
     * Default package for generated Kotlin objects.
     *
     * Defaults to [DEFINITIONS_PACKAGE]. A source-set-specific package can override this value.
     */
    public val definitionsPackage: Property<String> =
        objects.property(String::class.java).convention(DEFINITIONS_PACKAGE)

    /**
     * Name of the profile whose definitions should be applied.
     *
     * Leave this property unset or blank to generate only shared and source-set definitions. A non-blank name not
     * registered with [profile] causes the generation task to fail with a descriptive error.
     */
    public val activeProfile: Property<String> = objects.property(String::class.java)

    internal val profileDefinitions: MapProperty<String, Any> =
        objects.mapProperty(String::class.java, Any::class.java).convention(emptyMap())

    internal val profileNames: SetProperty<String> =
        objects.setProperty(String::class.java).convention(emptySet())

    internal val sourceSets: NamedDomainObjectContainer<PreProcessorSourceSet> =
        objects.domainObjectContainer(PreProcessorSourceSet::class.java) { name ->
            PreProcessorSourceSet(name, objects, providerFactory)
        }
    internal val computedDefinitionActions = mutableListOf<() -> Unit>()

    init {
        onComputedDefinition = {
            computedDefinitionActions.forEach { action -> action() }
        }
        sourceSets.maybeCreate("main")
    }

    /**
     * Configures definitions for one Kotlin source set.
     *
     * The plugin registers a dedicated generation task and output directory for each configured source set other than
     * the plugin's default (`main` on Kotlin/JVM or `commonMain` on Kotlin Multiplatform). When a Kotlin plugin is
     * applied, [name][PreProcessorSourceSet.name] must identify one of its source sets. Names must be unique ignoring
     * case to avoid generated task and output-directory collisions.
     *
     * @param name existing or intended Kotlin source-set name.
     * @param action configuration applied to the source-set definitions.
     */
    public fun sourceSet(name: String, action: Action<in PreProcessorSourceSet>) {
        require(name.matches(Regex("[A-Za-z][A-Za-z0-9_]*"))) {
            "Source-set name must start with a letter and contain only letters, digits, or underscores: '$name'"
        }
        val conflictingName = sourceSets.names.firstOrNull { it != name && it.equals(name, ignoreCase = true) }
        require(conflictingName == null) {
            "Source-set names must be unique ignoring case: '$name' conflicts with '$conflictingName'"
        }
        action.execute(sourceSets.maybeCreate(name))
    }

    /**
     * Registers a named set of definitions that can be selected with [activeProfile].
     *
     * Profile values overlay shared definitions, while source-set-specific values take precedence over both. Profile
     * names are case-sensitive, must not be blank, and should not include secrets because generated values are compiled
     * into the application.
     *
     * @param name case-sensitive profile name.
     * @param action profile values, declared with the same [PreProcessorDefinitionSpec.define] methods as shared values.
     */
    public fun profile(name: String, action: Action<in PreProcessorDefinitionSpec>) {
        require(name.isNotBlank()) { "Profile name must not be blank" }
        profileNames.add(name)
        val profile = PreProcessorDefinitionSpec(
            profileDefinitions,
            providerFactory,
            profileDefinitionPrefix(name),
        )
        action.execute(profile)
        if (profile.hasComputedDefinitions) {
            hasComputedDefinitions = true
            onComputedDefinition()
        }
    }
}

internal fun profileDefinitionPrefix(profileName: String): String = "${profileName.length}:$profileName"