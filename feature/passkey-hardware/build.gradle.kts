plugins {
    id("vetra.android.library")
}

android {
    namespace = "dev.tedbin.vetra.feature.passkeyhardware"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:dal-verifier"))
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
