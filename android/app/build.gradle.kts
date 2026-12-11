import java.util.Properties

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
        versionCode = 803
        versionName = "0.8.3"
        // Permite probar el aviso con el código actual sin rebajar el código de instalación.
        providers.gradleProperty("versionPrueba").orNull?.let { versionName = it }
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

    // Un APK por arquitectura no ahorra nada: no hay código nativo propio.
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
