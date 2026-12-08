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
            // Shrunk and obfuscated as in any host's release: if the sample needs a rule of its own
            // to work, the library is missing it in compose/consumer-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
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

    testOptions {
        unitTests {
            // Robolectric renders the screens with the merged resources of the sample.
            isIncludeAndroidResources = true
            // The README pictures: -Pscreenshots records them with Roborazzi into images/,
            // -Pscreenshots=verify compares instead. Without the property the test skips itself.
            all { test ->
                providers.gradleProperty("screenshots").orNull?.let { mode ->
                    test.systemProperty("screenshots.dir", rootProject.file("images").absolutePath)
                    val roborazzi = if (mode == "verify") "verify" else "record"
                    test.systemProperty("roborazzi.test.$roborazzi", "true")
                }
            }
        }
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

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}