import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// 读仓库根的 secrets.properties（不进 git，模板是 secrets.example.properties）；文件不存在时 key 为空，照样能编译。
// Reads secrets.properties in the repository root (kept out of git; the template is secrets.example.properties);
// without the file the key is empty and the build still works.
val secretsFile = rootProject.file("secrets.properties")
val secrets = Properties()
if (secretsFile.exists()) {
    secretsFile.inputStream().use { stream -> secrets.load(stream) }
}
val itadApiKey = secrets.getProperty("ITAD_API_KEY", "")

// 正式签名的四项也在 secrets.properties；有一项没填就不签，release 只产出未签名的 APK，绝不退回 debug 签名。
// The four release signing entries also live in secrets.properties; if any is missing the release build stays
// unsigned rather than falling back to the debug key.
val releaseStoreFilePath = secrets.getProperty("RELEASE_STORE_FILE", "")
val releaseStorePassword = secrets.getProperty("RELEASE_STORE_PASSWORD", "")
val releaseKeyAlias = secrets.getProperty("RELEASE_KEY_ALIAS", "")
val releaseKeyPassword = secrets.getProperty("RELEASE_KEY_PASSWORD", "")
val releaseSigningValues = listOf(releaseStoreFilePath, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
val hasReleaseSigning = releaseSigningValues.all { value -> value.isNotBlank() }

/**
 * 把「主.次.修订」（可带 `-xxx` 后缀）换算成 versionCode：主 × 10000 + 次 × 100 + 修订，次和修订不能超过 99。
 * Converts "major.minor.patch" (optionally with a `-xxx` suffix) to a versionCode: major × 10000 + minor × 100 +
 * patch, with minor and patch at most 99.
 *
 * 后缀不参与换算，所以 `1.0.0-beta` 和 `1.0.0` 的 versionCode 一样，正式版能直接覆盖装在测试版上。
 * The suffix is ignored, so `1.0.0-beta` and `1.0.0` share a versionCode and the release installs over the test build.
 */
fun versionCodeFor(versionName: String): Int {
    val coreVersion = versionName.substringBefore("-")
    val parts = coreVersion.split(".")
    require(parts.size == 3) { "Version '$versionName' must look like major.minor.patch" }

    val numbers = parts.map { part -> part.toIntOrNull() ?: error("Version '$versionName' has a non-numeric part") }
    val major = numbers[0]
    val minor = numbers[1]
    val patch = numbers[2]
    require(minor in 0..99 && patch in 0..99) { "Version '$versionName': minor and patch must be 0 to 99" }

    val versionCode = major * 10000 + minor * 100 + patch
    require(versionCode > 0) { "Version '$versionName' gives versionCode 0; it must be positive" }
    return versionCode
}

// 版本号由发版 workflow 从 tag 传入（`-PappVersionName=1.2.3`）；本机编译不传，用带 -dev 的开发版本号。
// The release workflow passes the version from the tag (`-PappVersionName=1.2.3`); local builds pass nothing and get
// a -dev version.
val appVersionName = providers.gradleProperty("appVersionName").getOrElse("0.0.1-dev")
val appVersionCode = versionCodeFor(appVersionName)

android {
    namespace = "io.github.johnwes7.steal"
    // Compose 1.13（BOM 2026.11.01）要求用 37.1 以上的 API 编译；只影响编译，不改 targetSdk。
    // Compose 1.13 (BOM 2026.11.01) needs API 37.1 or later to compile against; targetSdk is unaffected.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.johnwes7.steal"
        minSdk = 24
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // 生成 BuildConfig.ITAD_API_KEY，由 config/Config.kt 读。
        // Generates BuildConfig.ITAD_API_KEY, which config/Config.kt reads.
        buildConfigField("String", "ITAD_API_KEY", "\"$itadApiKey\"")
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                // 相对路径从仓库根算；keystore 建议放仓库外。
                // Relative paths resolve from the repository root; keeping the keystore outside the repository is advised.
                storeFile = rootProject.file(releaseStoreFilePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            // 整个 App 交给 R8（压缩、混淆、优化）；不用实验的 packageScope 只优化部分包，那样会把 kotlin.text 的类挪出包，
            // 没优化的 OkHttp 一调用就 IllegalAccessError。
            // R8 shrinks, obfuscates and optimizes the whole app; the experimental packageScope (optimizing only some
            // packages) moved kotlin.text classes out of their package and the unoptimized OkHttp crashed with
            // IllegalAccessError.
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        // minSdk 是 24，而 shared 用的 kotlinx-datetime 在 JVM 上靠 java.time（API 26 起才有）：打开 desugaring，
        // 由构建把 java.time 补进 APK，否则 Android 7.x 上一换算时区就崩。
        // minSdk is 24, while shared's kotlinx-datetime relies on java.time on the JVM (API 26 and up): desugaring lets
        // the build bundle java.time into the APK; without it, time zone conversions crash on Android 7.x.
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        // AGP 默认不生成 BuildConfig，自定义字段要先打开。
        // AGP does not generate BuildConfig by default; custom fields need it turned on.
        buildConfig = true
    }
    // 按 res/values-* 目录自动生成 App 支持的语言列表（Android 13+ 系统设置里给 App 选语言用），默认语言写在
    // res/resources.properties；加了新的翻译目录就会自动出现在列表里。
    // Generates the app's language list (for picking the app language in Android 13+ system settings) from the
    // res/values-* folders, with the default language in res/resources.properties; a new translation folder shows
    // up in the list automatically.
    androidResources {
        generateLocaleConfig = true
    }
    // App Bundle 默认按语言拆分，手机只下载系统语言的资源；App 里能单独选语言，所以所有语言都要打进去。
    // App Bundles split by language by default, so phones download only the system language's resources; the app
    // can pick its own language, so every language has to be included.
    bundle {
        language {
            enableSplit = false
        }
    }
}

dependencies {
    // 上面 compileOptions 打开的 desugaring 用的库。
    // The library behind the desugaring turned on in compileOptions above.
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    implementation(project(":shared"))
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.ui.compose.material3)
    implementation(libs.kotlinx.serialization.core)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}