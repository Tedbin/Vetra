plugins {
    id("vetra.android.library")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.tedbin.vetra.core.designsystem"
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core:icon-loader"))
    implementation(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.haze)
    implementation(libs.haze.glass)

    testImplementation(libs.junit)
}
