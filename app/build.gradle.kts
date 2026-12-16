import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firma de release: solo si el entorno trae TODO el material (CI con secretos o tools/make-keystore.sh).
// Sin él, release se firma con la clave debug de AGP para que el APK sea INSTALABLE (un release sin firmar
// no se instala). Cada firma debug es distinta por máquina: para poder ACTUALIZAR sobre una instalación
// previa hay que firmar siempre con la misma clave (ver README).
val releaseKeystore: File? = System.getenv("ANUBIS_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let(::file)
val releaseSigningReady: Boolean =
    releaseKeystore?.isFile == true &&
        !System.getenv("ANUBIS_KEYSTORE_PASSWORD").isNullOrBlank() &&
        !System.getenv("ANUBIS_KEY_ALIAS").isNullOrBlank() &&
        !System.getenv("ANUBIS_KEY_PASSWORD").isNullOrBlank()

android {
    namespace = "org.anubisblack.assistral"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.anubisblack.assistral"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "2.1.0-OMEGA"
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("anubisRelease") {
                storeFile = releaseKeystore
                storePassword = System.getenv("ANUBIS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANUBIS_KEY_ALIAS")
                keyPassword = System.getenv("ANUBIS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (releaseSigningReady) {
                signingConfigs.getByName("anubisRelease")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    buildFeatures { compose = true }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/DEPENDENCIES")
    }

    // El lint de release no debe impedir el APK; el informe sigue disponible con `./gradlew lintDebug`.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(project(":anubis-core"))
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.9.2")
    // FragmentActivity la necesitan BiometricPrompt y el diálogo HITL; se declara explícita, no por transitiva.
    implementation("androidx.fragment:fragment-ktx:1.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.core:core-ktx:1.13.1")
}
