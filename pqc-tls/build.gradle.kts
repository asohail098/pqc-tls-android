import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
}

group = "com.github.asohail098"
version = libs.versions.pqcTls.get()

android {
    namespace = "com.pqctls"
    compileSdk = 37

    defaultConfig {
        // Conscrypt's own minimum, so adopting the library never forces an app to drop older phones.
        minSdk = 21
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("String", "VERSION", "\"${libs.versions.pqcTls.get()}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

kotlin {
    // Apps on Kotlin 2.2 or later can read this library's metadata, and its stdlib requirement stays old.
    coreLibrariesVersion = "2.2.0"
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_2)
        apiVersion.set(KotlinVersion.KOTLIN_2_2)
    }
}

dependencies {
    api(libs.conscrypt.android)
    api(libs.coroutines.core.library)
    // Only needed by apps that call PqcTls.interceptor(); apps without OkHttp do not get it.
    compileOnly(libs.okhttp.compile)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.compile)
}

publishing {
    publications {
        register<MavenPublication>("release") {
            artifactId = "pqc-tls"
            afterEvaluate { from(components["release"]) }
        }
    }
}
