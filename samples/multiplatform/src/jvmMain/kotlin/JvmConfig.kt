import samples.multiplatform.generated.JvmBuildConfig
import samples.multiplatform.generated.SharedBuildConfig

fun jvmConfiguration(): String =
    "${sharedConfiguration()}:${JvmBuildConfig.JVM_ONLY}:${SharedBuildConfig.APP_VERSION}"