plugins {
    id("com.android.application")
}

dependencies {
    implementation("androidx.activity:activity:1.9.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
}

android {
    namespace = "vn.edu.buacombencon"
    compileSdk = 36
    defaultConfig {
        applicationId = "vn.edu.buacombencon"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0-ui"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
