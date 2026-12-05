plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val buildNum = (project.findProperty("buildNum") as String?)?.toIntOrNull() ?: 1
android {
    namespace = "com.shafin.networkspeedmeter"
    compileSdk = 34
    defaultConfig { applicationId = "com.shafin.networkspeedmeter"; minSdk = 29; targetSdk = 34; versionCode = buildNum; versionName = "1.1.$buildNum" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.appcompat:appcompat:1.7.0"); implementation("androidx.core:core-ktx:1.13.1"); implementation("androidx.preference:preference-ktx:1.2.1") }
