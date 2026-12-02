import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Release signing key, kept outside the project (see docs/SETUP.md). Override the location with -Psaarathi.signing=<file>.
val signingProps = Properties().apply {
    val f = rootProject.file((project.findProperty("saarathi.signing") as String?) ?: "../../Saarathi-signing/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKey = signingProps.getProperty("storeFile")?.let { file(it).exists() } == true

val abiList = (project.findProperty("saarathi.abis") as String? ?: "arm64-v8a").split(",")

// Personal build (default): the three scripture PDFs and the As It Is edition pack are packed into the APK, so nothing
// has to be linked or imported on the phone. Build with -Psaarathi.bundleSources=false for a copy that is safe to share
// (the As It Is book is copyrighted); that build falls back to linking the user's own PDFs in Setup.
// Default: bundle when the owner's files are present (they are not in the public repository).
val bundledSourceFiles = listOf(
    "../scripture-sources/Bhagavad_gita-As_It_Is-Original_authorized_Macmillan_edition.pdf",
    "../scripture-sources/Bhagavad_Gita_As_It_Is-Only_Shlokas.pdf",
    "../scripture-sources/Mahabharata (Unabridged in English).pdf",
    "../dist/gita_as_it_is_pack.json",
).map { rootProject.file(it) }
val bundleSources = (project.findProperty("saarathi.bundleSources") as String?)?.toBoolean()
    ?: bundledSourceFiles.all { it.exists() }
val bundledSourcesDir = layout.buildDirectory.dir("generated/bundledSources/assets")
val copyBundledSources = tasks.register<Sync>("copyBundledSources") {
    val sources = rootProject.file("../scripture-sources")
    from(sources) {
        include("Bhagavad_gita-As_It_Is-Original_authorized_Macmillan_edition.pdf")
        rename { "gita_as_it_is.pdf" }
    }
    from(sources) {
        include("Bhagavad_Gita_As_It_Is-Only_Shlokas.pdf")
        rename { "gita_slokas.pdf" }
    }
    from(sources) {
        include("Mahabharata (Unabridged in English).pdf")
        rename { "mahabharata.pdf" }
    }
    from(rootProject.file("../dist/gita_as_it_is_pack.json")) {
        rename { "gita_as_it_is_pack.json" }
    }
    into(bundledSourcesDir.map { it.dir("bundled") })
    doLast {
        val names = destinationDir.list()?.toSet() ?: emptySet()
        val expected = setOf("gita_as_it_is.pdf", "gita_slokas.pdf", "mahabharata.pdf", "gita_as_it_is_pack.json")
        check(names.containsAll(expected)) { "Missing bundled sources: ${expected - names}" }
    }
}

android {
    namespace = "com.saarathi.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.saarathi.app"
        minSdk = 28
        targetSdk = 35
        versionCode = 9
        versionName = "0.3.6"
        buildConfigField("boolean", "BUNDLED_SOURCES", bundleSources.toString())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += abiList
        }
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    // Inference code must always be optimized, even in the debug variant: ggml at -O0 is 20x slower.
                    "-DCMAKE_BUILD_TYPE=Release",
                    "-DANDROID_STL=c++_shared",
                    "-DGGML_OPENMP=OFF",
                    "-DGGML_LLAMAFILE=OFF",
                    "-DLLAMA_CURL=OFF",
                    "-DLLAMA_BUILD_TESTS=OFF",
                    "-DLLAMA_BUILD_EXAMPLES=OFF",
                    "-DLLAMA_BUILD_SERVER=OFF",
                    "-DLLAMA_BUILD_TOOLS=OFF",
                    "-DLLAMA_BUILD_COMMON=ON"
                )
                cppFlags += listOf("-std=c++17", "-fexceptions", "-frtti")
            }
        }
    }

    signingConfigs {
        if (hasReleaseKey) create("saarathi") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        // Both build types use the owner's key when it is present, so a debug build can be installed over the
        // release build (and back) without uninstalling. Without the key, builds fall back to the debug key.
        val signing = if (hasReleaseKey) signingConfigs.getByName("saarathi") else signingConfigs.getByName("debug")
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signing
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signing
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    ndkVersion = "27.2.12479018"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }
    // The bundled scripture database is already compressed well; keep it stored so it can be copied fast.
    androidResources {
        noCompress += listOf("db", "gguf", "onnx", "pdf")
    }
    if (bundleSources) {
        sourceSets["main"].assets.srcDir(bundledSourcesDir)
    }
}

if (bundleSources) {
    tasks.named("preBuild") { dependsOn(copyBundledSources) }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.devanagari)
    implementation(libs.coil.compose)
    implementation(libs.onnxruntime.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.tooling)
}
