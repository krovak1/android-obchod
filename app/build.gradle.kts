plugins { id("com.android.application") }

android {
    namespace = "cz.marek.appforge"
    compileSdk = 36

    defaultConfig {
        applicationId = "cz.marek.appforge"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }

    // Trvalý klíč z tajných proměnných GitHubu. Bez něj se sestaví jen zkušební APK a vydání nevznikne.
    val ks = System.getenv("KEYSTORE_FILE").orEmpty()
    signingConfigs {
        if (ks.isNotEmpty()) create("vlastni") {
            storeFile = file(ks)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (ks.isNotEmpty()) "vlastni" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
    // katalog.json je v kořenu, aby šel upravit rovnou na GitHubu; aplikace si nese kopii pro první spuštění
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("katalog"))
    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

val katalog = tasks.register<Copy>("katalog") {
    from(rootProject.file("katalog.json"))
    into(layout.buildDirectory.dir("katalog"))
}
tasks.named("preBuild") { dependsOn(katalog) }
