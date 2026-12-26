plugins {
    id("com.android.application") version "9.3.2" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.10" apply false
}

tasks.register("testDebugUnitTest") {
    group = "verification"
    description = "Runs debug unit tests for both app flavors and the Starlink provider."
    dependsOn(":app:testPlayDebugUnitTest", ":app:testGithubDebugUnitTest")
    dependsOn(gradle.includedBuild("starlink-provider").task(":testDebugUnitTest"))
}
