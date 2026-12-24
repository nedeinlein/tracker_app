plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }
android {
 namespace = "com.routinetracker"
 compileSdk = 35
 defaultConfig { applicationId = "com.routinetracker"; minSdk = 26; targetSdk = 35; versionCode = 2; versionName = "1.1" }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 signingConfigs {
  getByName("debug") {
   if (System.getenv("ROUTINE_KEYSTORE") != null) {
    storeFile = file(System.getenv("ROUTINE_KEYSTORE"))
    storePassword = System.getenv("ROUTINE_STORE_PASSWORD")
    keyAlias = System.getenv("ROUTINE_KEY_ALIAS")
    keyPassword = System.getenv("ROUTINE_KEY_PASSWORD")
   }
  }
  create("release") {
   storeFile = System.getenv("ROUTINE_KEYSTORE")?.let(::file)
   storePassword = System.getenv("ROUTINE_STORE_PASSWORD")
   keyAlias = System.getenv("ROUTINE_KEY_ALIAS")
   keyPassword = System.getenv("ROUTINE_KEY_PASSWORD")
  }
 }
 buildTypes {
  getByName("release") {
   signingConfig = signingConfigs.getByName("release")
  }
 }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.10.0")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.foundation:foundation")
 implementation("androidx.room:room-runtime:2.6.1")
 implementation("androidx.room:room-ktx:2.6.1")
 ksp("androidx.room:room-compiler:2.6.1")
 implementation("androidx.work:work-runtime-ktx:2.10.0")
}
