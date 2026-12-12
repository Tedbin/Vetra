plugins {
    id("vetra.android.library")
}

android {
    namespace = "dev.tedbin.vetra.core.dalverifier"
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
