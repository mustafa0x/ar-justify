plugins {
    id("com.android.library") version "9.1.0"
}

android {
    namespace = "com.nuqayah.arjustify"
    compileSdk = 36

    defaultConfig {
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets["test"].resources.srcDir("../test/fixtures")
    sourceSets["androidTest"].assets.srcDir("../test/fixtures")
}

dependencies {
    compileOnly("androidx.annotation:annotation-jvm:1.9.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.google.code.gson:gson:2.11.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
}
