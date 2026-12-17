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
            }

            main {
                dependencies {
                    implementation(libs.jetbrains.kotlinx.serialization.json)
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
