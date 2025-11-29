plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.hygienic"  // ✅ משאיר כמו הקבצים שלך
    compileSdk = 35

    defaultConfig {
        applicationId = "com.maorbashan.hygienic"  // ✅ שם חוקי לGoogle Play
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "1.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        create("release") {
            // החלף את הנתיב והפרטים שלך כאן:
            storeFile = file("../hygienic-release-key.keystore")
            storePassword = "Alexmaor2705"  // החלף בסיסמה האמיתית
            keyAlias = "hygienic"
            keyPassword = "Alexmaor2705"   // החלף בסיסמה האמיתית
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    packagingOptions {
        exclude("META-INF/DEPENDENCIES")
        exclude("META-INF/LICENSE")
        exclude("META-INF/LICENSE.txt")
        exclude("META-INF/NOTICE")
        exclude("META-INF/NOTICE.txt")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    bundle {
        language {
            enableSplit = false
        }
    }
}

dependencies {
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.cardview:cardview:1.0.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation ("com.opencsv:opencsv:5.7.1")

    // Apache POI for Excel files
    implementation("org.apache.poi:poi:5.2.3") {
        exclude(group = "org.apache.poi", module = "poi-ooxml")
        exclude(group = "org.apache.poi", module = "poi-ooxml-full")
        exclude(group = "org.apache.poi", module = "poi-ooxml-schemas")
    }
    implementation("org.apache.poi:poi-ooxml:5.2.3")
    implementation("org.apache.commons:commons-compress:1.21")
    implementation("org.apache.logging.log4j:log4j-core:2.18.0")
    implementation("org.apache.logging.log4j:log4j-api:2.18.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.6.4")
    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}