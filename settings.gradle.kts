pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "FamilyChaos"

include(":core:protocol", ":core:gameengine", ":core:audio", ":core:networking")
include(":games:animalchaos", ":games:rollingball", ":games:orchestra")
include(":app")
