plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    id("maven-publish")
}

android {
    // Its own namespace, so the library drops into any app without a clash with the host's
    // resources: everything it ships lands in `com.nmd.assistantkit.R`.
    namespace = "com.nmd.assistantkit"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("consumer-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions {
        // The history writes down texts as they read on screen, so its test needs the real ones.
        unitTests.isIncludeAndroidResources = true
        // The training test teaches a model for each of its folds at once, and 512 MB are no longer enough for that.
        unitTests.all { it.maxHeapSize = "1g" }
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

room {
    // The shape of the database, version by version: a later change writes its migration against it.
    schemaDirectory("$projectDir/schemas")
}

java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi"
        )
    }
}

dependencies {
    // Only Compose, lifecycle and Room for what is kept on the device: the library brings no network
    // layer, no image loader and no navigation library along. Everything app-specific reaches it
    // through `AssistantHost`.
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.compose.foundation.layout)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // The database needs a Context and SQLite; both come from here, without a device.
    testImplementation(libs.robolectric)

    // `org.json` sits in android.jar only as a stub whose every method throws. The history writes
    // its JSON with it, so the JVM tests need the real library.
    testImplementation(libs.org.json)
}

publishing {
    publications {
        create<MavenPublication>("release") {
            groupId = "com.nmd.assistantkit"
            artifactId = "compose"
            version = project.property("VERSION_NAME") as String

            afterEvaluate {
                from(components["release"])
            }

            pom {
                name.set("assistantkit-compose")
                description.set("An offline, on-device assistant for Android apps built with Jetpack Compose and Material 3: a chat screen, intent matching, multi-step flows, speech input and history - your app only brings its skills.")
                url.set("https://github.com/michael-winkler/AssistantKit")

                licenses {
                    license {
                        name.set("Apache License 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    }
                }

                developers {
                    developer {
                        id.set("michael-winkler")
                        name.set("Michael Winkler")
                    }
                }

                scm {
                    connection.set("scm:git:git://github.com/michael-winkler/AssistantKit.git")
                    developerConnection.set("scm:git:ssh://github.com/michael-winkler/AssistantKit.git")
                    url.set("https://github.com/michael-winkler/AssistantKit")
                }
            }
        }
    }
}