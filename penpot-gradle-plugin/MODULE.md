# Module penpot-gradle-plugin

### Apply the plugin

```kotlin
// build.gradle.kts
plugins {
    id("com.javiersc.penpot") version "$version"
}
```

### Usage

```kotlin
penpot {
    fileId("00000000-0000-0000-0000-000000000000")
    packageName("com.example.design")
    name("Sample")
    material3()
    components { strict() }
}
```

It generates `SampleTheme` from the committed Penpot tokens, and a composable per Penpot component,
into `commonMain` of a Kotlin Multiplatform project.

Check the README.md for more info
