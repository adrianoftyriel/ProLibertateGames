import javax.xml.parsers.DocumentBuilderFactory
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.w3c.dom.Element

plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Mirrors app/build.gradle.kts exactly so Android, Linux, and Windows builds
// share one version sequence and channel identity.
val buildChannel = System.getenv("PLG_CHANNEL").orEmpty()
val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "").toIntOrNull() ?: 0
val stampVersion = buildChannel.isNotEmpty() && runNumber > 0
val runOffset = (project.findProperty("plgVersionRunOffset") as String?)?.toIntOrNull() ?: 0
val buildNumber = runNumber + runOffset
val versionSeries = (project.findProperty("plgVersionSeries") as String?) ?: "1.0"
val isDevBuild = buildChannel != "production"

val computedVersionCode = if (stampVersion) buildNumber else 1
val computedVersionName = when {
    stampVersion && buildChannel == "production" -> "$versionSeries.$buildNumber"
    stampVersion -> "$versionSeries.$buildNumber-dev"
    isDevBuild -> "$versionSeries.0-dev"
    else -> "$versionSeries.0"
}
val computedAppName = if (isDevBuild) "Pro Libertate Games DEV" else "Pro Libertate Games"

val generatePlgBuildInfo by tasks.registering {
    val outDir = layout.buildDirectory.dir("generated/plgBuildInfo/kotlin")
    inputs.property("devBuild", isDevBuild)
    inputs.property("versionCode", computedVersionCode)
    inputs.property("versionName", computedVersionName)
    inputs.property("appName", computedAppName)
    outputs.dir(outDir)

    doLast {
        val pkgDir = outDir.get().asFile.resolve("org/prolibertate/games")
        pkgDir.mkdirs()
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
        pkgDir.resolve("PlgBuildInfo.kt").writeText(
            """
            package org.prolibertate.games

            object PlgBuildInfo {
                const val DEV_BUILD: Boolean = $isDevBuild
                const val VERSION_CODE: Int = $computedVersionCode
                const val VERSION_NAME: String = "${esc(computedVersionName)}"
                const val APP_NAME: String = "${esc(computedAppName)}"
                const val BASE_URL: String = "https://apps.saskvalleytech.com/plg"
            }
            """.trimIndent() + "\n"
        )
    }
}

val generatePlgStrings by tasks.registering {
    val xmlDir = layout.projectDirectory.dir("src/commonI18n/i18n/values")
    val outDir = layout.buildDirectory.dir("generated/plgStrings/kotlin")
    inputs.files(fileTree(xmlDir) { include("strings*.xml") })
    outputs.dir(outDir)

    doLast {
        val pkgDir = outDir.get().asFile.resolve("org/prolibertate/games/i18n")
        pkgDir.mkdirs()

        val files = xmlDir.asFile.listFiles { f ->
            f.isFile && f.name.startsWith("strings") && f.extension == "xml"
        }?.sortedBy { it.name }.orEmpty()

        val stringNames = linkedSetOf<String>()
        val pluralNames = linkedSetOf<String>()
        val dbf = DocumentBuilderFactory.newInstance()
        for (file in files) {
            val root = dbf.newDocumentBuilder().parse(file).documentElement
            val children = root.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i) as? Element ?: continue
                val name = node.getAttribute("name")
                if (name.isBlank()) continue
                when (node.tagName) {
                    "string" -> stringNames += name
                    "plurals" -> pluralNames += name
                }
            }
        }

        val fileListLiteral = files.joinToString(",\n        ") { "\"${it.name}\"" }
        val strProps = stringNames.joinToString("\n    ") { "val $it = StringKey(\"$it\")" }
        val plrProps = pluralNames.joinToString("\n    ") { "val $it = PluralKey(\"$it\")" }

        pkgDir.resolve("Str.kt").writeText(
            """
            package org.prolibertate.games.i18n

            internal val STRING_XML_FILES: List<String> = listOf(
                $fileListLiteral
            )

            object Str {
                $strProps
            }

            object Plr {
                $plrProps
            }
            """.trimIndent() + "\n"
        )
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "org.prolibertate.games.resources"
    generateResClass = always
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
                implementation("androidx.datastore:datastore-preferences-core:1.1.1")
            }
        }

        val jvmCommonMain by creating {
            dependsOn(commonMain)
            kotlin.srcDir(generatePlgBuildInfo)
            kotlin.srcDir(generatePlgStrings)
        }

        val androidMain by getting {
            dependsOn(jvmCommonMain)
            dependencies {
                implementation("androidx.core:core-ktx:1.13.1")
                implementation("androidx.activity:activity-compose:1.9.0")
                implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
                implementation("androidx.datastore:datastore-preferences:1.1.1")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
            }
        }

        val desktopMain by getting {
            dependsOn(jvmCommonMain)
            resources.srcDir("src/commonAudio")
            resources.srcDir("src/commonI18n")
            dependencies {
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
                implementation("org.jmdns:jmdns:3.5.9")
            }
        }

        val commonTest by getting

        val jvmCommonTest by creating {
            dependsOn(commonTest)
            resources.srcDir("src/commonAudio")
            resources.srcDir("src/commonI18n")
            dependencies {
                implementation("junit:junit:4.13.2")
            }
        }

        val androidUnitTest by getting {
            dependsOn(jvmCommonTest)
        }

        val desktopTest by getting {
            dependsOn(jvmCommonTest)
        }
    }
}

android {
    namespace = "org.prolibertate.games.shared"
    compileSdk = 34

    defaultConfig {
        minSdk = 24
    }

    sourceSets["main"].res.srcDir("src/commonAudio")
    sourceSets["main"].resources.srcDir("src/commonI18n")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

tasks.withType<KotlinCompilationTask<*>>().configureEach {
    dependsOn(generatePlgBuildInfo, generatePlgStrings)
}
