import org.gradle.plugin.devel.tasks.PluginUnderTestMetadata

hubdle {
    config {
        analysis()
        documentation { api() }
        explicitApi()
        publishing()
    }
    kotlin {
        jvm {
            features { //
                jvmVersion(JavaVersion.VERSION_17)
                kotest()
                serialization()
            }

            main {
                dependencies {
                    compileOnly(libs.jetbrains.compose.gradle.plugin)
                    compileOnly(libs.jetbrains.kotlin.gradle.plugin)
                }
            }

            integrationTest {
                dependencies {
                    implementation(libs.jetbrains.compose.gradle.plugin)
                    implementation(libs.jetbrains.kotlin.compose.compiler.gradle.plugin)
                    implementation(libs.jetbrains.kotlin.gradle.plugin)
                }
            }
        }
    }

    gradle {
        plugin {
            gradlePlugin {
                plugins {
                    create("PenpotPlugin") {
                        id = "com.javiersc.penpot"
                        displayName = "Penpot"
                        description = "Generate Compose Multiplatform themes and components from Penpot designs"
                        implementationClass = "com.javiersc.penpot.gradle.plugin.PenpotPlugin"
                        tags.set(
                            listOf(
                                "penpot",
                                "design-tokens",
                                "design-system",
                                "compose",
                                "compose-multiplatform",
                            )
                        )
                    }
                }
            }
        }
    }
}

// The coordinates of the Compose libraries that the generated code uses, which the plugin adds to
// `commonMain`, with the versions of the catalog
val penpotLibraries: TaskProvider<WriteProperties> by
    tasks.registering(WriteProperties::class) {
        destinationFile.set(layout.buildDirectory.file("generated/penpot/libraries.properties"))
        fun library(key: String, library: Provider<MinimalExternalModuleDependency>) {
            property(key, library.map { "${it.group}:${it.name}:${it.version}" })
        }
        library("compose.runtime", libs.jetbrains.compose.runtime)
        library("compose.foundation", libs.jetbrains.compose.foundation)
        library("compose.ui", libs.jetbrains.compose.ui.asProvider())
        library("compose.material3", libs.jetbrains.compose.material3)
        library("haze", libs.chrisbanes.haze.asProvider())
        library("haze.blur", libs.chrisbanes.haze.blur)
        library("materialkolor.palette", libs.jordond.materialkolor.palette)
        library("calendar", libs.kizitonwose.calendar.compose)
        library("datetime", libs.jetbrains.kotlinx.datetime)
        library("compose.resources", libs.jetbrains.compose.components.resources)
        library("compose.navigation", libs.jetbrains.navigation.compose)
        library("compose.ui.test", libs.jetbrains.compose.ui.test)
        library("coroutines.test", libs.jetbrains.kotlinx.coroutines.test)
    }

tasks.withType<ProcessResources>().configureEach {
    if (name == "processResources") {
        from(penpotLibraries) { into("com/javiersc/penpot/gradle/plugin/internal") }
    }
}

// The functional tests apply the plugins of Compose and Kotlin Multiplatform, which the plugin only
// compiles against
val pluginUnderTestClasspath: Configuration by configurations.creating

dependencies { //
    pluginUnderTestClasspath(libs.jetbrains.compose.gradle.plugin)
    pluginUnderTestClasspath(libs.jetbrains.kotlin.compose.compiler.gradle.plugin)
    pluginUnderTestClasspath(libs.jetbrains.kotlin.gradle.plugin)
}

tasks.withType<PluginUnderTestMetadata>().configureEach { //
    pluginClasspath.from(pluginUnderTestClasspath)
}
