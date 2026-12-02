plugins {
    id("com.android.application")
}

android {
    namespace = "com.sahed.slideshow"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.sahed.slideshow"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.coordinatorlayout:coordinatorlayout:1.2.0")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
}

// Keep a single, conveniently named installable debug build at the project root.
val stageInstallable = tasks.register("stageInstallable") {
    val apk = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
    val destination = rootProject.layout.projectDirectory.file("app.apk")
    dependsOn("assembleDebug")
    inputs.file(apk)
    outputs.file(destination)
    doLast { apk.get().asFile.copyTo(destination.asFile, overwrite = true) }
}
