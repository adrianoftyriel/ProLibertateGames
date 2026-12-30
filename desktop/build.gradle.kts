import org.gradle.api.attributes.Category
import org.gradle.api.attributes.LibraryElements
import org.gradle.api.attributes.Usage
import org.gradle.api.attributes.java.TargetJvmEnvironment
import org.gradle.api.file.DuplicatesStrategy
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val ktorVersion = "3.0.2"
    implementation(project(":shared"))
    implementation(compose.desktop.common)
    implementation("androidx.datastore:datastore-preferences-core:1.1.1")
    implementation("io.ktor:ktor-server-core:$ktorVersion")
    implementation("io.ktor:ktor-server-cio:$ktorVersion")
    runtimeOnly(compose.desktop.currentOs)
}

fun Configuration.configureDesktopDistAttributes() {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(TargetJvmEnvironment.TARGET_JVM_ENVIRONMENT_ATTRIBUTE, objects.named(TargetJvmEnvironment.STANDARD_JVM))
        attribute(KotlinPlatformType.attribute, KotlinPlatformType.jvm)
    }
}

val linuxX64Dist by configurations.creating {
    configureDesktopDistAttributes()
}

val windowsX64Dist by configurations.creating {
    configureDesktopDistAttributes()
}

dependencies {
    linuxX64Dist(compose.desktop.linux_x64)
    windowsX64Dist(compose.desktop.windows_x64)
}

val stageLinuxLibs by tasks.registering(Sync::class) {
    dependsOn(tasks.jar)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    into(layout.buildDirectory.dir("staged/linux-x64/app"))
    from(configurations.runtimeClasspath.map { cp ->
        cp.filter { !it.name.startsWith("skiko-awt-runtime-") }
    })
    from(linuxX64Dist)
    from(tasks.jar)
}

val stageWindowsLibs by tasks.registering(Sync::class) {
    dependsOn(tasks.jar)
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    into(layout.buildDirectory.dir("staged/windows-x64/app"))
    from(configurations.runtimeClasspath.map { cp ->
        cp.filter { !it.name.startsWith("skiko-awt-runtime-") }
    })
    from(windowsX64Dist)
    from(tasks.jar)
}

compose.desktop {
    application {
        mainClass = "org.prolibertate.games.desktop.MainKt"
    }
}
