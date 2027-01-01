plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }
android {
 namespace = "com.routinetracker"
 compileSdk = 36
 defaultConfig { applicationId = "com.routinetracker"; minSdk = 26; targetSdk = 35; versionCode = 7; versionName = "1.6" }
 buildFeatures { compose = true; buildConfig = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 signingConfigs { getByName("debug") { if (System.getenv("ROUTINE_KEYSTORE") != null) { storeFile = file(System.getenv("ROUTINE_KEYSTORE")); storePassword = System.getenv("ROUTINE_STORE_PASSWORD"); keyAlias = System.getenv("ROUTINE_KEY_ALIAS"); keyPassword = System.getenv("ROUTINE_KEY_PASSWORD") } } }
}
dependencies {
 implementation("androidx.health.connect:connect-client:1.1.0")
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.10.0")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.room:room-runtime:2.6.1")
 implementation("androidx.room:room-ktx:2.6.1")
 ksp("androidx.room:room-compiler:2.6.1")
 implementation("androidx.work:work-runtime-ktx:2.10.0")
}
