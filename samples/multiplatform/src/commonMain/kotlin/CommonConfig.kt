import samples.multiplatform.generated.SharedBuildConfig

fun sharedConfiguration(): String = "${SharedBuildConfig.APP_VERSION}:${SharedBuildConfig.API_BASE_URL}"