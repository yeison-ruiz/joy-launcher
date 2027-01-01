plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// La API key de Google Maps llega desde el secret MAPS_API_KEY de GitHub (o local.properties).
val mapsKey: String = System.getenv("MAPS_API_KEY")
    ?: run {
        val f = rootProject.file("local.properties")
        if (f.exists()) {
            f.readLines().firstOrNull { it.startsWith("MAPS_API_KEY=") }?.substringAfter("=")
        } else null
    } ?: ""

val runNumber: Int = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.yeison.joylauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yeison.joylauncher"
        minSdk = 26
        targetSdk = 35
        versionCode = runNumber
        versionName = "1.$runNumber"
        // Solo procesadores ARM (pantallas de carro y celulares): la APK pesa menos
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            if (System.getenv("JOY_EMULADOR") != null) abiFilters += "x86_64"
        }
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
        buildConfigField("boolean", "HAS_MAPS_KEY", if (mapsKey.isNotBlank()) "true" else "false")
        buildConfigField("String", "MAPS_KEY", "\"$mapsKey\"")
        val spotifyId = System.getenv("SPOTIFY_CLIENT_ID")?.takeIf { it.isNotBlank() } ?: "b7afc3c826124967bcb86340a1461043"
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$spotifyId\"")
        val groqKey = System.getenv("GROQ_API_KEY") ?: ""
        buildConfigField("String", "GROQ_KEY", "\"$groqKey\"")
    }

    signingConfigs {
        create("joy") {
            storeFile = file("joy.keystore")
            storePassword = "joylauncher"
            keyAlias = "joy"
            keyPassword = "joylauncher"
        }
    }

    buildTypes {
        release {
            // Código optimizado y más liviano: arranca y se mueve más fluido
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("joy")
        }
        debug {
            signingConfig = signingConfigs.getByName("joy")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    androidResources { noCompress += "sonido" }      // se lee por pedazos
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Mapa libre. La versión OpenGL: la pantalla del carro no tiene Vulkan
    implementation("org.maplibre.gl:android-sdk-opengl:13.0.2")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.maps.android:maps-compose:6.4.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // "Oye Joy": reconocimiento de voz sin internet
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    // La voz natural (Supertonic) sin internet, y con qué abrir su archivo
    implementation("k2fsa:sherpa-onnx-static-link-onnxruntime:1.13.8@aar")
    implementation("org.apache.commons:commons-compress:1.27.1")
    // Ubicación de Google: la misma que usan Google Maps y Waze
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // Pruebas unitarias (GPS, flecha y ruta simulados)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
