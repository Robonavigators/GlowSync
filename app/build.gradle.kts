plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.robonavigators.glowsync"
    compileSdk = 35
    defaultConfig { applicationId = "com.robonavigators.glowsync"; minSdk = 26; targetSdk = 35; versionCode = 2; versionName = "2.0.0"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner" }
    buildFeatures { compose = true }
    // Netty's individual JAR indexes are not used by the APK. Retain merged
    // version metadata and all other library resources.
    packaging.resources.excludes += "META-INF/INDEX.LIST"
    packaging.resources.merges += "META-INF/io.netty.versions.properties"
    // Share the same broker session exercised against the isolated Mosquitto fixture.
    sourceSets.getByName("main").java.srcDir("../tools/mqtt-contract/src/main/java")
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation("com.hivemq:hivemq-mqtt-client:1.4.2")
    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.core:core-ktx:1.16.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:core:1.5.0")
    androidTestImplementation("androidx.test:runner:1.5.2")
}
