import java.util.Properties

val localProps = Properties().apply {
    file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

plugins {
    id("com.android.application") version "8.13.0"
}

layout.buildDirectory.set(file("build-gradle"))

android {
    namespace = "com.reoitapp.inkremote"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.reoitapp.inkremote"
        minSdk = 24
        targetSdk = 36
        versionCode = 10
        versionName = "1.3.3"
    }

    sourceSets["main"].apply {
        manifest.srcFile("playstore/AndroidManifest.xml")
        java.setSrcDirs(listOf("src"))
        res.setSrcDirs(listOf("res"))
    }

    val uploadStore = localProps.getProperty("upload.storeFile")
    signingConfigs {
        if (uploadStore != null) {
            create("upload") {
                storeFile = file(uploadStore)
                storePassword = localProps.getProperty("upload.storePassword")
                keyAlias = localProps.getProperty("upload.keyAlias")
                keyPassword = localProps.getProperty("upload.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (uploadStore != null) {
                signingConfig = signingConfigs.getByName("upload")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}
