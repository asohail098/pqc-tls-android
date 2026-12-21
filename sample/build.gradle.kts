plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.pqctls.sample"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.pqctls.sample"
        // Compose needs 23; the library itself supports 21.
        minSdk = 23
        targetSdk = 37
        versionCode = 1
        versionName = libs.versions.pqcTls.get()
    }

    buildTypes {
        release {
            // Minified like our production apps, to prove the library's consumer rules are enough.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":pqc-tls"))
    // -PokhttpVersion=4.12.0 builds the sample against an older OkHttp, like our existing apps use.
    implementation("com.squareup.okhttp3:okhttp:${findProperty("okhttpVersion") ?: libs.versions.okhttp.get()}")
    implementation(libs.coroutines.android)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
}
