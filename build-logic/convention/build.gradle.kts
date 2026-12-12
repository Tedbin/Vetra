plugins {
    `kotlin-dsl`
}

group = "dev.tedbin.vetra.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    compileOnly("com.android.tools.build:gradle:${libs.versions.agp.get()}")
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
}

gradlePlugin {
    plugins {
        register("vetraArchitectureGuard") {
            id = "vetra.architecture.guard"
            implementationClass = "dev.tedbin.vetra.buildlogic.VetraArchitectureGuardPlugin"
        }
        register("vetraAndroidLibrary") {
            id = "vetra.android.library"
            implementationClass = "dev.tedbin.vetra.buildlogic.VetraAndroidLibraryConventionPlugin"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}
