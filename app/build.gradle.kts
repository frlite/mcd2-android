plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 签名口令优先取 -P 参数 / 环境变量，未配置时使用随仓库提供的专用签名密钥默认值。
// 该密钥只用于本粉丝工具的自动更新，不用于任何敏感数据。
fun secret(name: String, fallback: String): String =
    providers.gradleProperty(name)
        .orElse(providers.environmentVariable(name))
        .getOrElse(fallback)

val keystoreFile = rootProject.file("keystore/mcd2-release.jks")
val keystorePassword = secret("MCD2_STORE_PASSWORD", "mcd2android")
val keyAliasName = secret("MCD2_KEY_ALIAS", "mcd2")
val keyPasswordValue = secret("MCD2_KEY_PASSWORD", "mcd2android")

// CI 用运行编号递增 versionCode，方便覆盖安装；本地构建固定为 1
val buildRunNumber = providers.environmentVariable("GITHUB_RUN_NUMBER")
    .orNull?.toIntOrNull()

android {
    namespace = "com.frlite.mcd2"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.frlite.mcd2"
        minSdk = 24
        targetSdk = 34
        // CI 用运行编号递增 versionCode，方便覆盖安装；本地构建固定为 1
        versionCode = buildRunNumber ?: 1
        versionName = if (buildRunNumber != null) "1.0.$buildRunNumber" else "1.0.0"
    }

    signingConfigs {
        create("release") {
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = keyAliasName
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        viewBinding = true
        buildConfig = true
    }

    lint {
        abortOnError = false
    }
}

tasks.register("printSigningStatus") {
    doLast {
        println("keystore = ${keystoreFile.absolutePath}")
        println("keystore exists = ${keystoreFile.exists()}")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.activity:activity-ktx:1.8.2")
    implementation("androidx.webkit:webkit:1.8.0")
}
