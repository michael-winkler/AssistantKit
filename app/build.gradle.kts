plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.nmd.assistantKitSample"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.nmd.assistantKit"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = project.property("VERSION_NAME") as String
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            // The sample is never published to a store; signing with the debug key lets the release
            // build be installed as it is.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(project(":compose"))
}