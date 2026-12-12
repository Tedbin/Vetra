plugins {
    id("vetra.android.library")
    alias(libs.plugins.metro)
}

android {
    namespace = "dev.tedbin.vetra.core.storagesaf"
}

dependencies {
    api(project(":core:model"))
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
