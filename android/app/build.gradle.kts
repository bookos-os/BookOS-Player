import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// La clave de firma vive fuera del repositorio. Sin ella el release sale sin
// firmar y Android no lo instala: es a propósito, para no publicar nunca un APK
// firmado con la clave de depuración (no podría actualizarse luego).
val firma = Properties().apply {
    val archivo = File(System.getProperty("user.home"), ".config/bookos-player/android-firma.properties")
    if (archivo.isFile) archivo.inputStream().use(::load)
}

// Opt-in for publisher builds only. The public identifier and SDK do not
// belong in user settings. Keep the official AAR out of this checkout.
val discordAar = providers.gradleProperty("bookosDiscordSdkAar")
    .orElse(providers.environmentVariable("BOOKOS_DISCORD_ANDROID_AAR")).orNull?.let(::File)
val discordId = providers.gradleProperty("bookosDiscordAppId")
    .orElse(providers.environmentVariable("BOOKOS_DISCORD_APP_ID")).orNull
val discordAbis = discordAar?.let { aar ->
    require(aar.isAbsolute && aar.isFile && aar.extension == "aar") {
        "BookOS Discord: provide the absolute path to the official Android AAR."
    }
    ZipFile(aar).use { zip ->
        val abis = listOf("arm64-v8a", "armeabi-v7a", "x86_64").filter { abi ->
            zip.getEntry("jni/$abi/libdiscord_partner_sdk.so") != null ||
                zip.getEntry("prefab/modules/discord_partner_sdk/libs/android.$abi/libdiscord_partner_sdk.so") != null
        }
        require(abis.isNotEmpty()) { "BookOS Discord: the official AAR must contain Android libraries." }
        abis
    }
}.orEmpty()
if (discordAar != null) {
    require(discordId?.matches(Regex("[1-9][0-9]{16,19}")) == true && discordId?.toULongOrNull() != null) {
        "BookOS Discord: set the public Application ID in the build configuration."
    }
}

android {
    namespace = "com.bookos.player"
    // 37.2 y no 37: Compose 1.13 exige compilar contra la revisión menor 37.1 o posterior.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.bookos.player"
        minSdk = 26
        testInstrumentationRunner = "com.bookos.player.PruebaFundido"
        targetSdk = 37
        versionCode = 806
        versionName = "0.8.6"
        // Permite probar el aviso con el código actual sin rebajar el código de instalación.
        providers.gradleProperty("versionPrueba").orNull?.let { versionName = it }
    }

    if (discordAar == null) {
        sourceSets.named("main") { kotlin.directories += "src/noDiscord/java" }
    } else {
        flavorDimensions += "presence"
        productFlavors {
            create("discord") {
                dimension = "presence"
                manifestPlaceholders["bookosDiscordScheme"] = "discord-$discordId"
                buildConfigField("String", "BOOKOS_DISCORD_APPLICATION", "\"$discordId\"")
                ndk { abiFilters.addAll(discordAbis) }
                externalNativeBuild {
                    cmake { arguments += "-DANDROID_STL=c++_shared" }
                }
            }
        }
        externalNativeBuild { cmake { path = file("src/discord/cpp/CMakeLists.txt") } }
    }

    signingConfigs {
        if (firma.isNotEmpty()) {
            create("release") {
                storeFile = File(firma.getProperty("storeFile"))
                storePassword = firma.getProperty("storePassword")
                keyAlias = firma.getProperty("keyAlias")
                keyPassword = firma.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    // Sin Discord opcional la aplicación no contiene código nativo propio.
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        prefab = discordAar != null
    }

    androidResources {
        generateLocaleConfig = true
    }

    packaging {
        resources.excludes += listOf("META-INF/*.version", "kotlin/**", "DebugProbesKt.bin")
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

base {
    archivesName = "BookOS-Player-${android.defaultConfig.versionName}"
}

dependencies {
    if (discordAar != null) {
        implementation(files(discordAar))
        implementation("androidx.browser:browser:1.8.0")
    }
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1") {
        // El extractor usa Context de Rhino directamente, no el puente javax.script de Java SE.
        exclude(group = "org.mozilla", module = "rhino-engine")
    }
    implementation(libs.coroutines.android)
    implementation(libs.profileinstaller)
    // Escáner del QR de vínculo: muchas cámaras (la de LineageOS incluida) leen
    // el QR pero no abren enlaces bookosplayer://. ZXing solo el núcleo, sin
    // su actividad; CameraX porque la API de Camera2 a pelo son cientos de líneas.
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
}
