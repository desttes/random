plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "teleprompter.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "teleprompter.app"
        minSdk = 30
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Compresses the speech library, for a smaller download.
    testOptions { unitTests.isIncludeAndroidResources = true }
    packaging { jniLibs.useLegacyPackaging = true }
}

dependencies {
    implementation(project(":core"))
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    val camerax = "1.4.2"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("com.alphacephei:vosk-android:0.3.70@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}

val checkModel by tasks.registering {
    val conf = file("src/main/assets/model/conf/model.conf")
    doLast { if (!conf.exists()) throw GradleException("Speech model missing. Run ./get-model.sh first.") }
}
tasks.named("preBuild") { dependsOn(checkModel) }
