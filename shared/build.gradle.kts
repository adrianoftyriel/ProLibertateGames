import javax.xml.parsers.DocumentBuilderFactory
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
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
val isDevBuild = buildChannel != "production"
val prodVersionSeries = (project.findProperty("plgVersionSeries") as String?) ?: "1.0"
val devVersionSeries = (project.findProperty("plgDevVersionSeries") as String?)
    ?.takeIf { it.isNotBlank() } ?: prodVersionSeries
val versionSeries = if (isDevBuild) devVersionSeries else prodVersionSeries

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

// Android's aapt rules for a string body: outer quotes and backslash escapes.
fun plgUnescape(raw: String): String {
    val body = if (raw.length >= 2 && raw.startsWith('"') && raw.endsWith('"')) {
        raw.substring(1, raw.length - 1)
    } else {
        raw
    }
    val out = StringBuilder(body.length)
    var i = 0
    while (i < body.length) {
        val c = body[i]
        if (c == '\\' && i + 1 < body.length) {
            when (val n = body[i + 1]) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'u' -> {
                    out.append(body.substring(i + 2, i + 6).toInt(16).toChar())
                    i += 4
                }
                else -> out.append(n)
            }
            i += 2
        } else {
            out.append(c)
            i++
        }
    }
    return out.toString()
}

// A Kotlin string literal for [s], with nothing left for the compiler to interpret.
fun plgLiteral(s: String): String {
    val out = StringBuilder(s.length + 2).append('"')
    for (c in s) {
        when {
            c == '\\' -> out.append("\\\\")
            c == '"' -> out.append("\\\"")
            c == '$' -> out.append("\\$")
            c == '\n' -> out.append("\\n")
            c == '\t' -> out.append("\\t")
            c == '\r' -> out.append("\\r")
            c < ' ' -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> out.append(c)
        }
    }
    return out.append('"').toString()
}

/** One language's strings and plurals, as read from its `values*` directory. */
class PlgStringTable(val tag: String) {
    val strings = linkedMapOf<String, String>()
    val plurals = linkedMapOf<String, LinkedHashMap<String, String>>()
}

val generatePlgStrings by tasks.registering {
    val i18nDir = layout.projectDirectory.dir("src/commonI18n/i18n")
    val outDir = layout.buildDirectory.dir("generated/plgStrings/kotlin")
    inputs.files(fileTree(i18nDir) { include("values*/strings*.xml") })
    outputs.dir(outDir)

    doLast {
        val pkgDir = outDir.get().asFile.resolve("org/prolibertate/games/i18n")
        pkgDir.deleteRecursively()
        pkgDir.mkdirs()

        // Every locale directory: "values" is English, "values-xx" is language xx.
        val localeDirs = i18nDir.asFile.listFiles { f -> f.isDirectory && f.name.startsWith("values") }
            ?.sortedBy { it.name }.orEmpty()
        val dbf = DocumentBuilderFactory.newInstance()
        val tables = localeDirs.map { dir ->
            val table = PlgStringTable(dir.name.removePrefix("values").removePrefix("-").ifEmpty { "en" })
            val files = dir.listFiles { f ->
                f.isFile && f.name.startsWith("strings") && f.extension == "xml"
            }?.sortedBy { it.name }.orEmpty()
            for (file in files) {
                val root = dbf.newDocumentBuilder().parse(file).documentElement
                val children = root.childNodes
                for (i in 0 until children.length) {
                    val node = children.item(i) as? Element ?: continue
                    val name = node.getAttribute("name")
                    if (name.isBlank()) continue
                    when (node.tagName) {
                        "string" -> table.strings[name] = plgUnescape(node.textContent)
                        "plurals" -> {
                            val items = node.getElementsByTagName("item")
                            table.plurals[name] = (0 until items.length).associateTo(linkedMapOf()) {
                                val item = items.item(it) as Element
                                item.getAttribute("quantity") to plgUnescape(item.textContent)
                            }
                        }
                    }
                }
            }
            table
        }
        val english = tables.first { it.tag == "en" }

        pkgDir.resolve("Str.kt").writeText(buildString {
            appendLine("package org.prolibertate.games.i18n")
            appendLine()
            appendLine("object Str {")
            english.strings.keys.forEach { appendLine("    val $it = StringKey(\"$it\")") }
            appendLine("}")
            appendLine()
            appendLine("object Plr {")
            english.plurals.keys.forEach { appendLine("    val $it = PluralKey(\"$it\")") }
            appendLine("}")
        })

        // The tables are filled by many small functions rather than one: a JVM
        // method is capped at 64 KiB of bytecode, and one put per string would
        // overflow it many times over.
        val chunk = 250
        pkgDir.resolve("StringTables.kt").writeText(buildString {
            appendLine("package org.prolibertate.games.i18n")
            appendLine()
            appendLine("/** Every shipped language's strings, compiled from `src/commonI18n/i18n/values*`. */")
            appendLine("internal object StringTables {")
            appendLine("    val languages: List<String> = listOf(${tables.joinToString { plgLiteral(it.tag) }})")
            appendLine()
            appendLine("    fun strings(tag: String): Map<String, String> = when (tag) {")
            tables.forEach { appendLine("        ${plgLiteral(it.tag)} -> strings_${it.tag}()") }
            appendLine("        else -> error(\"no strings for \$tag\")")
            appendLine("    }")
            appendLine()
            appendLine("    fun plurals(tag: String): Map<String, Map<String, String>> = when (tag) {")
            tables.forEach { appendLine("        ${plgLiteral(it.tag)} -> plurals_${it.tag}()") }
            appendLine("        else -> error(\"no plurals for \$tag\")")
            appendLine("    }")
            appendLine("}")
            for (table in tables) {
                val stringChunks = table.strings.entries.chunked(chunk)
                appendLine()
                appendLine("private fun strings_${table.tag}(): Map<String, String> {")
                appendLine("    val m = LinkedHashMap<String, String>(${table.strings.size * 2})")
                stringChunks.indices.forEach { appendLine("    strings_${table.tag}_$it(m)") }
                appendLine("    return m")
                appendLine("}")
                stringChunks.forEachIndexed { index, entries ->
                    appendLine()
                    appendLine("private fun strings_${table.tag}_$index(m: MutableMap<String, String>) {")
                    entries.forEach { (k, v) -> appendLine("    m[${plgLiteral(k)}] = ${plgLiteral(v)}") }
                    appendLine("}")
                }
                val pluralChunks = table.plurals.entries.chunked(chunk / 2)
                appendLine()
                appendLine("private fun plurals_${table.tag}(): Map<String, Map<String, String>> {")
                appendLine("    val m = LinkedHashMap<String, Map<String, String>>(${table.plurals.size * 2})")
                pluralChunks.indices.forEach { appendLine("    plurals_${table.tag}_$it(m)") }
                appendLine("    return m")
                appendLine("}")
                pluralChunks.forEachIndexed { index, entries ->
                    appendLine()
                    appendLine("private fun plurals_${table.tag}_$index(m: MutableMap<String, Map<String, String>>) {")
                    entries.forEach { (k, forms) ->
                        val body = forms.entries.joinToString { (q, v) -> "${plgLiteral(q)} to ${plgLiteral(v)}" }
                        appendLine("    m[${plgLiteral(k)}] = linkedMapOf($body)")
                    }
                    appendLine("}")
                }
            }
        })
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

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
    }

    // iOS builds only on a Mac (the GitHub mirror's ios.yml). On Linux the
    // Gradle plugin disables these targets, so the Android and desktop tasks
    // run exactly as they did before.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }

    sourceSets {
        val ktorVersion = "3.0.3"

        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
                implementation("io.ktor:ktor-client-core:$ktorVersion")
                implementation("io.ktor:ktor-client-websockets:$ktorVersion")
                implementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
                implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
            }
            kotlin.srcDir(generatePlgBuildInfo)
            kotlin.srcDir(generatePlgStrings)
        }

        val nonWebMain by creating {
            dependsOn(commonMain)
            dependencies {
                implementation("androidx.datastore:datastore-preferences-core:1.1.1")
                implementation("com.squareup.okio:okio:3.9.1")
            }
        }

        val jvmCommonMain by creating {
            dependsOn(nonWebMain)
            dependencies {
                implementation("io.ktor:ktor-client-cio:$ktorVersion")
            }
        }

        val iosMain by creating {
            dependsOn(nonWebMain)
            dependencies {
                implementation("io.ktor:ktor-client-darwin:$ktorVersion")
            }
        }

        val wasmJsMain by getting {
            dependsOn(commonMain)
            dependencies {
                implementation("io.ktor:ktor-client-js:$ktorVersion")
            }
        }

        val iosArm64Main by getting {
            dependsOn(iosMain)
        }

        val iosSimulatorArm64Main by getting {
            dependsOn(iosMain)
        }

        // Every iOS source set reaches UIKit, Foundation and POSIX through cinterop.
        listOf(iosMain, iosArm64Main, iosSimulatorArm64Main).forEach { sourceSet ->
            sourceSet.languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi")
            sourceSet.languageSettings.optIn("kotlinx.cinterop.BetaInteropApi")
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
