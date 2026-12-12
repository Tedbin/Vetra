plugins {
    id("vetra.android.library")
    alias(libs.plugins.metro)
}

android {
    namespace = "dev.tedbin.vetra.core.vaultnative"
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    api(project(":core:vault-api"))
    implementation("${libs.jna.aar.get()}@aar")
}
