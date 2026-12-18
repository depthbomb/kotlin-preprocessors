package io.github.depthbomb.kotlin.preprocessors.codegen

/**
 * Package where generated definition objects are emitted.
 *
 * Generated source files declare their object in this package. The value is stable because consumers reference the
 * generated type by name, so changing it would be a source-incompatible change.
 */
public const val DEFINITIONS_PACKAGE: String = "kotlincompile.definitions"

/**
 * Default generated object name used when no custom name is configured.
 *
 * The name is also used as the generated file name without the `.kt` extension.
 */
public const val DEFAULT_DEFINITIONS_OBJECT_NAME: String = "BuildConfig"
