plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// The first numbered CI build is workflow run 29 (0.1.0.1).
val scpBuildNumber = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull
    ?.toIntOrNull()?.let { (it - 28).coerceAtLeast(1) } ?: 1
val scpVersionCode = if (scpBuildNumber >= 75) 105 + scpBuildNumber else 100 + scpBuildNumber
val scpVersionName = run {
    file("src/main/assets/update_history.json").readLines().first { it.trimStart().startsWith("\"version\"") }
        .substringAfter(":").trim().trimEnd(',').trim('"')
}

// The legacy Supabase directory has no relay. Keep all peers on the same
// full protocol endpoint until the operator explicitly enables that relay.
val configuredOrigin = providers.environmentVariable("SCP_DIRECTORY_ORIGIN").orNull?.trim()?.trimEnd('/')
val directoryOrigin = (configuredOrigin?.takeIf {
    it.isNotEmpty() && (!it.endsWith("/functions/v1/scp-api") ||
        providers.environmentVariable("SCP_SUPABASE_RELAY_READY").orNull == "true")
} ?: "https://scp-messenger-directory.morozov-romchik.workers.dev").trimEnd('/')
val supabaseAnon = providers.environmentVariable("SCP_SUPABASE_ANON_KEY").orNull?.trim().orEmpty()
require(supabaseAnon.isEmpty() || supabaseAnon.matches(Regex("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"))) { "Expected legacy anon JWT" }
require(directoryOrigin.isEmpty() || directoryOrigin.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]{1,5})?(/functions/v1/scp-api)?"))) {
    "SCP_DIRECTORY_ORIGIN must be an HTTPS origin or scp-api endpoint"
}

android {
    namespace = "com.scp.messenger"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.scp.messenger"
        minSdk = 26
        targetSdk = 35
        versionCode = scpVersionCode
        versionName = scpVersionName
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"" + supabaseAnon + "\"")
        buildConfigField("String", "DIRECTORY_ORIGIN", "\"" + directoryOrigin + "\"")
    }
    val signingPath = providers.environmentVariable("SCP_KEYSTORE_PATH").orNull
    val signingPassword = providers.environmentVariable("SCP_KEYSTORE_PASSWORD").orNull
    signingConfigs {
        if (!signingPath.isNullOrBlank() && !signingPassword.isNullOrBlank()) {
            create("scpPermanent") {
                storeFile = file(signingPath)
                storeType = "PKCS12"
                storePassword = signingPassword
                keyAlias = "scp-messenger"
                keyPassword = signingPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            signingConfigs.findByName("scpPermanent")?.let { signingConfig = it }
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    implementation("io.github.webrtc-sdk:android:144.7559.01")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.camera:camera-core:1.4.1")
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-video:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

