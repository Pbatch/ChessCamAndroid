import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// v6 static INT8, pinned to a Hugging Face commit so a new upload can't change the model under a build
val modelFile = "chesscam-mobilenetv4-320-v6-cal-int8.tflite"
val modelCommit = "524098083f28970ad440e49431d18d3458603241"
val modelSha256 = "f036c0618eaba4027c08db29703aba055d3ae37d38c009fa0f927e0b77bae72e"

/** Downloads the model with its LICENSE and NOTICE, which have to travel with it, into the app's assets. */
@CacheableTask
abstract class FetchModel : DefaultTask() {
    @get:Input abstract val baseUrl: Property<String>

    @get:Input abstract val fileName: Property<String>

    @get:Input abstract val sha256: Property<String>

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun fetch() {
        val dir = outputDir.get().asFile
        fun download(name: String) = URI("${baseUrl.get()}/$name").toURL().openStream().use { it.readBytes() }
        val bytes = download(fileName.get())
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(hash == sha256.get()) { "${fileName.get()} has SHA-256 $hash, expected ${sha256.get()}" }
        dir.resolve(fileName.get()).writeBytes(bytes)
        for (name in listOf("LICENSE", "NOTICE")) {
            dir.resolve("model-$name").writeBytes(download(name))
        }
    }
}

val fetchModel = tasks.register<FetchModel>("fetchModel") {
    baseUrl = "https://huggingface.co/PBatch23888/chesscam-mobilenetv4/resolve/$modelCommit"
    fileName = modelFile
    sha256 = modelSha256
}

android {
    namespace = "net.chesscam.android"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "net.chesscam.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "MODEL_FILE", "\"$modelFile\"")
    }
    buildTypes {
        debug {
            // Phones, and the emulator
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        release {
            // Only phones, as the emulator's libraries would add 5.5 MB
            ndk { abiFilters += "arm64-v8a" }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // android.util.Log does nothing in unit tests, rather than throwing
    testOptions { unitTests.isReturnDefaultValues = true }
    lint {
        // Each mode's screen is split into private parts, which would otherwise need a dozen callbacks each
        disable += "ComposeViewModelForwarding"
    }
    packaging {
        jniLibs {
            // Stockfish is a program rather than a library, and can only be run once unpacked
            useLegacyPackaging = true
            // Already stripped
            keepDebugSymbols += "**/libstockfish.so"
        }
    }
    androidResources { noCompress += "tflite" }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(fetchModel, FetchModel::outputDir)
    }
}

// FaqTest reads the strings from here, so it has to run again when they change
tasks.withType<Test>().configureEach {
    inputs.dir("src/main/res").withPropertyName("res").withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    implementation(libs.chesscam.core)
    implementation(libs.litert)
    implementation(libs.activity.compose)
    implementation(libs.browser)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.ui)
    implementation(libs.coroutines.android)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.navigation.compose)
    implementation(libs.okhttp)

    lintChecks(libs.compose.lints)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.mockwebserver)
    // Android's own org.json is only a stub on the JVM
    testImplementation(libs.json)
}
