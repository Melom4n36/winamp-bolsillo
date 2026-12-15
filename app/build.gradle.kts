plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Número de compilación: CI usa el de la corrida; las compilaciones locales lo indican con
// KOSMOFONIC_VERSION_CODE (tools/compilar.ps1). Sin ninguno, 1 (como antes).
val runNumber = (System.getenv("KOSMOFONIC_VERSION_CODE") ?: System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "mx.isma.winampbolsillo"
    compileSdk = 36
    // NDK r28+ alinea las bibliotecas nativas a 16 KB por omisión (requisito de Google Play)
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.kosmofonic.app"
        minSdk = 26
        targetSdk = 36
        versionCode = runNumber
        versionName = "0.1.$runNumber"
        manifestPlaceholders["appLabel"] = "Kosmofonic"

        // Para el celular basta arm64; las pruebas en emulador compilan también x86_64 (-Pabis=...)
        val abis = (project.findProperty("abis") as String?)?.split(",") ?: listOf("arm64-v8a")
        ndk { abiFilters += abis }
        externalNativeBuild {
            cmake {
                // c++_shared: projectM y nuestro puente son dos .so; compartir la misma biblioteca de C++ es lo seguro
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    // Llave fija para que cada APK nuevo se instale encima del anterior.
    // Firma de producción (PREPARADA, INACTIVA): solo si el entorno define KOSMOFONIC_KEYSTORE. La llave
    // vive fuera del repositorio; ver docs/migracion-firma-y-datos.md. Sin la variable, todo sigue igual.
    val prodKeystore = System.getenv("KOSMOFONIC_KEYSTORE")
    signingConfigs {
        if (prodKeystore != null) {
            create("produccion") {
                storeFile = file(prodKeystore)
                storePassword = System.getenv("KOSMOFONIC_KS_PASS")
                keyAlias = System.getenv("KOSMOFONIC_KEY_ALIAS")
                keyPassword = System.getenv("KOSMOFONIC_KEY_PASS")
            }
        }
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (prodKeystore != null) signingConfigs.getByName("produccion") else signingConfigs.getByName("debug")
        }
        // Variante para probar y medir AL LADO de la instalación estable: otro id (com.kosmofonic.app.exp),
        // mismos binarios que release. No reemplaza ni toca la app estable ni sus datos.
        create("experimental") {
            initWith(getByName("release"))
            applicationIdSuffix = ".exp"
            versionNameSuffix = "-exp"
            manifestPlaceholders["appLabel"] = "Kosmofonic EXP"
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Por defecto Android ignora carpetas de assets que empiezan con "_" y archivos con ".":
    // muchos presets de MilkDrop se llaman así.
    androidResources {
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:!CVS:!thumbs.db:!picasa.ini:!*~"
    }

    // Lint con línea base: lo que ya existe en la compilación 54 queda registrado en lint-baseline.xml
    // y no bloquea; cualquier problema NUEVO sí detiene `lintRelease`. Si todavía no existe la línea base
    // (primera vez), no bloquea y tools/compilar.ps1 la genera. checkReleaseBuilds=false: lint no corre
    // dentro de assembleRelease (se ejecuta aparte para no alargar la compilación del APK).
    lint {
        checkReleaseBuilds = false
        baseline = file("lint-baseline.xml")
        abortOnError = file("lint-baseline.xml").exists()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = project.hasProperty("robolectric")
    }

    // Robolectric es opcional: solo se compila con -Probolectric (ver tools/compilar.ps1 -Robolectric)
    if (project.hasProperty("robolectric")) {
        sourceSets.getByName("test").java.srcDir("src/testRobolectric/java")
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-extractor:$media3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.documentfile:documentfile:1.0.1")

    testImplementation("junit:junit:4.13.2")
    if (project.hasProperty("robolectric")) {
        testImplementation("org.robolectric:robolectric:4.16")
        testImplementation("androidx.test:core:1.6.1")
    }
}
