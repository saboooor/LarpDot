plugins { id("com.android.application") }

android {
    namespace = "ca.saboor.larpdot.starlink"
    compileSdk = 37
    defaultConfig {
        applicationId = "ca.saboor.larpdot.starlink"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies { testImplementation("junit:junit:4.13.2") }
