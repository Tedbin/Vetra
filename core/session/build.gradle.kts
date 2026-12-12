plugins {
    id("vetra.android.library")
    alias(libs.plugins.metro)
}

android {
    namespace = "dev.tedbin.vetra.core.session"
}

dependencies {
    api(project(":core:model"))
    api(project(":core:vault-api"))
    api(project(":core:storage-saf"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
