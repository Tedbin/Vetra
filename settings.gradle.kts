pluginManagement {
    includeBuild("build-logic")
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

rootProject.name = "Vetra"

include(":app")
include(":core:model")
include(":core:vault-api")
include(":core:vault-native")
include(":core:storage-saf")
include(":core:dal-verifier")
include(":core:session")
include(":core:navigation")
include(":core:designsystem")
include(":core:icon-loader")
include(":feature:vault")
include(":feature:autofill")
include(":feature:passkey")
include(":feature:passkey-hardware")
include(":feature:steam")
include(":feature:dedup")
include(":feature:settings")
