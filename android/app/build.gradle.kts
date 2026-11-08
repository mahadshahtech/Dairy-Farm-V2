import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.dagger.hilt.android")
    id("com.google.devtools.ksp")
}

fun readLocalProperty(key: String): String? {
    val file = rootProject.file("local.properties")
    if (!file.exists()) return null
    val props = Properties()
    file.inputStream().use { props.load(it) }
    return props.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
}

/** Debug API base: -PapiBaseUrl= > env DAIRYFARM_API_BASE_URL > local.properties > emulator default. */
fun resolveDebugApiBase(): String {
    val fromProp = project.findProperty("apiBaseUrl") as String?
    if (!fromProp.isNullOrBlank()) return fromProp.trim().ensureTrailingSlash()
    val fromEnv = System.getenv("DAIRYFARM_API_BASE_URL")
    if (!fromEnv.isNullOrBlank()) return fromEnv.trim().ensureTrailingSlash()
    val fromLocal = readLocalProperty("dairyfarm.apiBaseUrl")
        ?: readLocalProperty("apiBaseUrl")
    if (!fromLocal.isNullOrBlank()) return fromLocal.ensureTrailingSlash()
    return "http://10.0.2.2:3010/"
}

/** Release API base: -PapiBaseUrl= (HTTPS only) or placeholder. Never inherits LAN HTTP defaults. */
fun resolveReleaseApiBase(): String {
    val fromProp = project.findProperty("apiBaseUrl") as String?
    val raw = when {
        !fromProp.isNullOrBlank() -> fromProp.trim()
        else -> "https://api.example.com/"
    }.ensureTrailingSlash()
    require(raw.startsWith("https://")) {
        "Release apiBaseUrl must use HTTPS (got: $raw). Do not pass LAN http:// URLs to assembleRelease."
    }
    return raw
}

fun String.ensureTrailingSlash(): String = if (endsWith("/")) this else "$this/"

android {
    namespace = "com.dairyfarm.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dairyfarm.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 13
        versionName = "0.13.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
        // Placeholder; buildTypes override with debug vs release URLs.
        buildConfigField("String", "API_BASE_URL", "\"https://api.example.com/\"")
    }

    // Signing: env vars preferred (CI/operator vault), else android/keystore.properties (gitignored).
    val storeFileEnv = System.getenv("DAIRYFARM_STORE_FILE")
    val storePasswordEnv = System.getenv("DAIRYFARM_STORE_PASSWORD")
    val keyAliasEnv = System.getenv("DAIRYFARM_KEY_ALIAS")
    val keyPasswordEnv = System.getenv("DAIRYFARM_KEY_PASSWORD")

    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val keystoreProperties = Properties()
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
    }

    val hasEnvSigning =
        !storeFileEnv.isNullOrBlank() &&
            !storePasswordEnv.isNullOrBlank() &&
            !keyAliasEnv.isNullOrBlank() &&
            !keyPasswordEnv.isNullOrBlank()
    val hasFileSigning = keystorePropertiesFile.exists() &&
        !keystoreProperties.getProperty("storeFile").isNullOrBlank()

    signingConfigs {
        if (hasEnvSigning || hasFileSigning) {
            create("release") {
                if (hasEnvSigning) {
                    storeFile = rootProject.file(storeFileEnv!!)
                    storePassword = storePasswordEnv
                    keyAlias = keyAliasEnv
                    keyPassword = keyPasswordEnv
                } else {
                    storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                    storePassword = keystoreProperties.getProperty("storePassword")
                    keyAlias = keystoreProperties.getProperty("keyAlias")
                    keyPassword = keystoreProperties.getProperty("keyPassword")
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            buildConfigField("String", "API_BASE_URL", "\"${resolveReleaseApiBase()}\"")
            if (hasEnvSigning || hasFileSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            buildConfigField("String", "API_BASE_URL", "\"${resolveDebugApiBase()}\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":core:designsystem"))

    val composeBom = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.google.android.material:material:1.12.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-moshi:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.squareup.moshi:moshi-kotlin:1.15.2")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.datastore:datastore-preferences:1.1.4")

    implementation("com.google.dagger:hilt-android:2.56.1")
    ksp("com.google.dagger:hilt-compiler:2.56.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.hilt:hilt-work:1.2.0")
    ksp("androidx.hilt:hilt-compiler:1.2.0")

    val room = "2.7.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")
    // SQLCipher at-rest encryption for farm-scoped Room DBs (Zetetic Community).
    implementation("net.zetetic:sqlcipher-android:4.9.0")
    implementation("androidx.sqlite:sqlite:2.5.0")

    implementation("androidx.work:work-runtime-ktx:2.10.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("androidx.room:room-testing:$room")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.14.1")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
}
