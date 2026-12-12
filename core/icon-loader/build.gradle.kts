plugins {
    id("vetra.android.library")
}

android {
    namespace = "dev.tedbin.vetra.core.iconloader"
}

dependencies {
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
}
