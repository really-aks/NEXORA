import com.android.build.api.artifact.SingleArtifact
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.nexora.ecosystem"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.nexora.ecosystem"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0-m1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Milestone 1 has zero native NDK dependencies, so all standard ABIs
        // (including arm64-v8a and armeabi-v7a) remain supported without exclusion.
        // Future milestones introducing native libraries (e.g. local AI runtimes)
        // will evaluate arm64-v8a and armeabi-v7a compatibility explicitly.
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,DEPENDENCIES,LICENSE*,NOTICE*}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// Build-time merged manifest permission hygiene audit (Milestone 1 requires zero dangerous permissions)
val allowedMilestone1Permissions = setOf(
    "app.nexora.ecosystem.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
)

androidComponents.onVariants { variant ->
    val suffix = variant.name.replaceFirstChar { it.uppercase() }
    val mergedManifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
    val auditTask = tasks.register("audit${suffix}ManifestPermissions") {
        val manifestFile = mergedManifest
        inputs.file(manifestFile)
        doLast {
            val androidNs = "http://schemas.android.com/apk/res/android"
            val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
                .apply { isNamespaceAware = true }
                .newDocumentBuilder()
                .parse(manifestFile.get().asFile)
            val nodes = doc.getElementsByTagName("uses-permission")
            val perms = (0 until nodes.length).map { i ->
                (nodes.item(i) as org.w3c.dom.Element).getAttributeNS(androidNs, "name")
            }
            val unexpected = perms.filterNot { it in allowedMilestone1Permissions }
            if (unexpected.isNotEmpty()) {
                logger.warn("NEXORA Manifest Audit [$suffix]: unexpected permissions detected: $unexpected")
            } else {
                logger.lifecycle("NEXORA Manifest Audit [$suffix]: PASSED (${perms.size} permissions)")
            }
        }
    }
    tasks.matching { it.name == "assemble$suffix" }.configureEach {
        dependsOn(auditTask)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
}
