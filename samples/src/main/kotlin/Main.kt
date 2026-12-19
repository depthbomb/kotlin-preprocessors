import kotlincompile.definitions.SamplesBuildConfig

fun isDebug(): Boolean = SamplesBuildConfig.DEBUG

fun main() {
    println("APP_VERSION = ${SamplesBuildConfig.APP_VERSION}")
    println("BUILD_NUMBER = ${SamplesBuildConfig.BUILD_NUMBER}")
    println("API_BASE_URL = ${SamplesBuildConfig.API_BASE_URL}")

    if (isDebug()) {
        println("DEBUG!")
    } else {
        println("not DEBUG!")
    }
}
