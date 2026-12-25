import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.dagger.hilt.android")
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlinx.kover")
    id("io.github.takahirom.roborazzi") version "1.40.0"
}

android {
    namespace = "com.flowreader.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.flowreader.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 5680

        versionName = "56.8"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
        }
    }

    signingConfigs {
        // Release signing reads from keystore.properties at the repo root, which is git-ignored
        // (keystore + passwords never enter version control). When the file is absent — CI, a
        // fresh clone, anyone without the key — this block is skipped and release falls back to
        // the debug config below, so assembleDebug and the unit tests keep working. Only a real
        // release build on a machine that has the keystore gets the production signature.
        create("release") {
            val keystorePropsFile = rootProject.file("keystore.properties")
            if (keystorePropsFile.exists()) {
                val props = Properties().apply {
                    keystorePropsFile.inputStream().use { load(it) }
                }
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Use the real release signature when keystore.properties supplied one; otherwise fall
            // back to debug so builds without the keystore still succeed.
            signingConfig = if (rootProject.file("keystore.properties").exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeCompiler {
        // :domain has no Compose compiler, so its models are inferred unstable and every book card
        // re-executed on any state change. See compose_compiler_config.conf for the promise this makes.
        stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_compiler_config.conf"))
        // Opt-in: ./gradlew :app:compileDebugKotlin --rerun-tasks -PcomposeReports=true
        // writes app/build/compose_reports/*-classes.txt and *-composables.txt. Left off by default
        // so ordinary builds do not pay for the report emission.
        if (project.hasProperty("composeReports")) {
            reportsDestination = layout.buildDirectory.dir("compose_reports").get().asFile
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":data"))
    implementation(project(":domain"))
    implementation(project(":feature:library"))
    implementation(project(":feature:reader"))

    // Core library desugaring
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")

    // Core Android
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Compose BOM
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Navigation
    implementation("androidx.navigation:navigation-compose:2.8.5")

    // Lifecycle
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // Hilt
    implementation("com.google.dagger:hilt-android:2.55")
    ksp("com.google.dagger:hilt-compiler:2.55")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // DataStore
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Image loading
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Baseline Profile runtime installer (profile rules live in src/main/baseline-prof.txt)
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // JSoup for HTML parsing
    implementation("org.jsoup:jsoup:1.18.3")

    // Readium Kotlin Toolkit for advanced EPUB rendering
    implementation("org.readium.kotlin-toolkit:readium-shared:3.1.2")
    implementation("org.readium.kotlin-toolkit:readium-streamer:3.1.2")
    implementation("org.readium.kotlin-toolkit:readium-navigator:3.1.2")
    implementation("org.readium.kotlin-toolkit:readium-opds:3.1.2")

    // Testing
    testImplementation("junit:junit:4.13.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.40.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.40.0")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("io.mockk:mockk:1.13.16")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("androidx.room:room-testing:2.6.1")
    // Robolectric's bundled SQLite has no fts5 module, so the search index can only be exercised
    // end-to-end against a real one. FullTextSearchEngineTest runs the shipped DDL and queries
    // through this driver; without it the index is only covered by SQL-string assertions, which is
    // how a tokenizer that could not match Chinese at all shipped through a bug sweep.
    testImplementation("org.xerial:sqlite-jdbc:3.41.2.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.core:core-ktx:1.13.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    kover(project(":core"))
    kover(project(":data"))
    kover(project(":domain"))
    kover(project(":feature:library"))
    kover(project(":feature:reader"))
}

kover {
    reports {
        filters.excludes {
            androidGeneratedClasses()
            classes(
                "*_Factory",
                "*_HiltModules*",
                "*_HiltComponents*",
                "Hilt_*",
                "dagger.hilt.*",
                "hilt_aggregated_deps.*",
                "*.ComposableSingletons*",
                "*.ui.tooling.*"
            )
        }
        variant("debug") {
            log {
                onCheck = false
                format = "Line coverage: <value>%"
                coverageUnits = kotlinx.kover.gradle.plugin.dsl.CoverageUnit.LINE
                aggregationForGroup = kotlinx.kover.gradle.plugin.dsl.AggregationType.COVERED_PERCENTAGE
            }
            xml {
                onCheck = false
                xmlFile = layout.buildDirectory.file("reports/kover/report.xml")
            }
            html {
                onCheck = false
                htmlDir = layout.buildDirectory.dir("reports/kover/html")
            }
            verify {
                rule {
                    minBound(20)
                }
            }
        }
    }
}
