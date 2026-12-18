import kotlincompile.definitions.SamplesBuildConfig

fun isDebug(): Boolean = SamplesBuildConfig.DEBUG

fun main() {
    println("APP_VERSION = ${SamplesBuildConfig.APP_VERSION}")
    println("BUILD_NUMBER = ${SamplesBuildConfig.BUILD_NUMBER}")

    if (isDebug()) {
        println("DEBUG!")
    } else {
        println("not DEBUG!")
    }
}
