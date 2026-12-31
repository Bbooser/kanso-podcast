import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val uploadProperties = Properties().apply {
    val config = rootProject.file("keystore.properties")
    if (config.isFile) config.inputStream().use(::load)
}
fun uploadValue(environment: String, property: String): String? =
    providers.environmentVariable(environment).orNull?.takeIf { it.isNotBlank() }
        ?: uploadProperties.getProperty(property)?.takeIf { it.isNotBlank() }
val uploadStore = uploadValue("KANSO_UPLOAD_STORE_FILE", "storeFile")
val uploadStorePassword = uploadValue("KANSO_UPLOAD_STORE_PASSWORD", "storePassword")
val uploadAlias = uploadValue("KANSO_UPLOAD_KEY_ALIAS", "keyAlias")
val uploadKeyPassword = uploadValue("KANSO_UPLOAD_KEY_PASSWORD", "keyPassword")
val hasUploadSigning = listOf(uploadStore, uploadStorePassword, uploadAlias, uploadKeyPassword).all { it != null }

val validateUploadSigning = tasks.register("validateUploadSigning") {
    group = "verification"
    description = "Checks local release signing configuration without printing secrets."
    doLast {
        check(hasUploadSigning) { "Firma de release incompleta. Configura KANSO_UPLOAD_STORE_FILE, KANSO_UPLOAD_STORE_PASSWORD, KANSO_UPLOAD_KEY_ALIAS y KANSO_UPLOAD_KEY_PASSWORD, o keystore.properties local. No se genera una release sin firma." }
        check(rootProject.file(uploadStore!!).isFile) { "El archivo de la clave de subida no existe. Revisa storeFile / KANSO_UPLOAD_STORE_FILE." }
    }
}

android {
    namespace = "com.kanso.podcast"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kanso.podcast"
        minSdk = 26
        targetSdk = 36
        versionCode = 49
        versionName = "0.4.31"
    }

    if (hasUploadSigning) signingConfigs.create("upload") {
        storeFile = rootProject.file(uploadStore!!)
        storePassword = uploadStorePassword
        keyAlias = uploadAlias
        keyPassword = uploadKeyPassword
    }
    buildTypes.getByName("release") {
        isDebuggable = false
        if (hasUploadSigning) signingConfig = signingConfigs.getByName("upload")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { unitTests { isIncludeAndroidResources = true; isReturnDefaultValues = true } }
    // Room schemas as debug assets so MigrationTestHelper can read them under Robolectric.
    sourceSets { getByName("debug").assets.srcDir("$projectDir/schemas") }
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(validateUploadSigning) }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.navigation:navigation-compose:2.9.1")
    implementation("androidx.media3:media3-exoplayer:1.7.1")
    implementation("androidx.media3:media3-session:1.7.1")
    implementation("androidx.media3:media3-ui:1.7.1")
    implementation("androidx.media3:media3-cast:1.7.1")
    implementation("androidx.mediarouter:mediarouter:1.7.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.2")
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit-ktx:1.2.1")
    testImplementation("androidx.room:room-testing:2.7.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}
