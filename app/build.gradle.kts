plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    val signingFile = System.getenv("FILEDEVICER_KEYSTORE_PATH")
    if (signingFile != null) {
        signingConfigs {
            create("filedevicer") {
                storeFile = file(signingFile)
                storePassword = System.getenv("FILEDEVICER_STORE_PASSWORD")
                keyAlias = "filedevicer"
                keyPassword = System.getenv("FILEDEVICER_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (signingFile != null) signingConfig = signingConfigs.getByName("filedevicer")
        }
    }
    namespace = "com.ultramin.filemanager"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.filedevicer.manager"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
