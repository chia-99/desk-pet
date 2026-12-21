plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "tw.deskpet"
    compileSdk = 35

    defaultConfig {
        applicationId = "tw.deskpet"
        minSdk = 26          // TYPE_APPLICATION_OVERLAY 從 Android 8 開始
        targetSdk = 35
        versionCode = 12
        versionName = "1.9"
    }

    // 正式簽章：GitHub 自動打包時從 Secret 還原金鑰（DESKPET_KEYSTORE 指到檔案）；
    // 本機沒有設定就用 debug 金鑰（目前兩者是同一把，覆蓋安裝不會衝突）
    val releaseKeystore = System.getenv("DESKPET_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (releaseKeystore != null) create("release") {
            storeFile = releaseKeystore
            storePassword = System.getenv("DESKPET_STORE_PASS") ?: "android"
            keyAlias = System.getenv("DESKPET_KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = System.getenv("DESKPET_KEY_PASS") ?: "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "release" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { t ->
            System.getProperty("shots")?.let { t.systemProperty("shots", it) }
            t.systemProperty("shotsDir", rootProject.file("screenshots").absolutePath)
            t.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
