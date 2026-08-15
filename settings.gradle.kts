pluginManagement {
    val localRepoProxy = providers.gradleProperty("localRepoProxy").orNull
    repositories {
        if (localRepoProxy != null) {
            maven { url = uri("$localRepoProxy/repo"); isAllowInsecureProtocol = true }
        } else {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}

dependencyResolutionManagement {
    val localRepoProxy = providers.gradleProperty("localRepoProxy").orNull
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (localRepoProxy != null) {
            maven { url = uri("$localRepoProxy/repo"); isAllowInsecureProtocol = true }
        } else {
            google()
            mavenCentral()
        }
    }
}

rootProject.name = "Vozumi"
include(":app")
