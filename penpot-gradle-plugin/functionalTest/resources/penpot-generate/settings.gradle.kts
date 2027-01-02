rootProject.name = "sample-orders"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

// Another folder with the same design finds what this one generated
buildCache { //
    local { directory = providers.gradleProperty("cache.directory").get() }
}
