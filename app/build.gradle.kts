import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Google Play yükleme anahtarı: imza.properties (derle.sh oluşturur, git'e girmez).
// Play App Signing açıkken bu yalnızca "yükleme" anahtarıdır; kaybolursa Play Console'dan sıfırlanabilir.
val signing = Properties().apply {
    val file = rootProject.file("imza.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.deotron.konsolwidget"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.deotron.konsolwidget"
        minSdk = 26
        targetSdk = 36
        versionCode = 70
        versionName = "2.29.0"
        // Yalnızca İngilizce ve Türkçe; kütüphanelerin getirdiği diğer diller pakete girmesin
        resourceConfigurations += listOf("en", "tr")
    }

    signingConfigs {
        create("release") {
            if (!signing.isEmpty) {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName(if (signing.isEmpty) "debug" else "release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-remoteviews:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
