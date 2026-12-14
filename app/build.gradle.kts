plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.metro)
}

val releaseKeystorePath = providers.environmentVariable("VETRA_KEYSTORE_PATH").orNull?.trim().orEmpty()
val releaseKeystorePassword = providers.environmentVariable("VETRA_KEYSTORE_PASSWORD").orNull.orEmpty()
val releaseKeyAlias = providers.environmentVariable("VETRA_KEY_ALIAS").orNull?.trim().orEmpty()
val releaseKeyPassword = providers.environmentVariable("VETRA_KEY_PASSWORD").orNull.orEmpty()

val hasReleaseSigningConfig = releaseKeystorePath.isNotEmpty()
if (hasReleaseSigningConfig) {
    val keystoreFile = file(releaseKeystorePath)
    if (!keystoreFile.isFile) {
        throw GradleException("VETRA_KEYSTORE_PATH does not point to an existing file: $releaseKeystorePath")
    }
    if (releaseKeystorePassword.isEmpty() || releaseKeyAlias.isEmpty() || releaseKeyPassword.isEmpty()) {
        throw GradleException(
            "Incomplete Release signing environment variables: VETRA_KEYSTORE_PATH is set, " +
                "so VETRA_KEYSTORE_PASSWORD, VETRA_KEY_ALIAS, and VETRA_KEY_PASSWORD must all be non-empty.",
        )
    }
}

android {
    namespace = "dev.tedbin.vetra"
    compileSdk = 37
    ndkVersion = "27.3.13750724"

    defaultConfig {
        applicationId = "dev.tedbin.vetra"
        minSdk = 35
        targetSdk = 37
        versionCode = 6
        versionName = "0.5.0-rc1"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseSigningConfig) {
            create("release") {
                storeFile = file(releaseKeystorePath)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigningConfig) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ndk {
                debugSymbolLevel = "FULL"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:vault-api"))
    implementation(project(":core:vault-native"))
    implementation(project(":core:storage-saf"))
    implementation(project(":core:dal-verifier"))
    implementation(project(":core:session"))
    implementation(project(":core:navigation"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:icon-loader"))
    implementation(project(":feature:vault"))
    implementation(project(":feature:autofill"))
    implementation(project(":feature:passkey"))
    implementation(project(":feature:passkey-hardware"))
    implementation(project(":feature:steam"))
    implementation(project(":feature:dedup"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.molecule.runtime)

    testImplementation(libs.junit)
}
