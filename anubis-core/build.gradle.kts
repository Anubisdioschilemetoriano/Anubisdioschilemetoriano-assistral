import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("java-library")
    kotlin("jvm")
}

// Sin `jvmToolchain(17)`: ese ajuste exige un JDK 17 exacto instalado (o un resolver foojay)
// y rompe el build en máquinas con JDK 21. Fijamos solo el bytecode objetivo: compila en 17 y 21.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    // `api`: estos tipos aparecen en la superficie pública del core (Flow, JsonObject, OkHttpClient).
    // Con `implementation`, el módulo :app falla con "Cannot access class okhttp3.OkHttpClient".
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.2")
    api("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnit()
    testLogging {
        events("passed", "skipped", "failed")
        showStandardStreams = false
    }
}
