# Penpot Gradle Plugin

Generate a Compose Multiplatform theme, and optionally a composable per component, from the design
tokens and the components of a [Penpot](https://penpot.app) file.

### Apply the plugin

```kotlin
// build.gradle.kts
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("com.javiersc.penpot") version "$version"
}
```

The generated code is added to `commonMain`, with the Compose libraries it uses.

### Usage

```kotlin
penpot {
    fileId("00000000-0000-0000-0000-000000000000")
    packageName("com.example.design")
    name("Sample") // generates `SampleTheme`
    material3() // the theme also provides `MaterialTheme`
    components {
        material3(themeGroup = "Style", theme = "Material")
        customMarks("heatmap")
        strict()
    }
}
```

The Penpot files are committed, so the build doesn't need Penpot to generate the code:

- `updatePenpotTokens` and `updatePenpotComponents` download the tokens and the components into
  `common/main/penpot/tokens.json` and `common/main/penpot/components.json`.
- `checkPenpotTokens` and `checkPenpotComponents`, which `check` runs, fail if they differ from
  Penpot.
- `generatePenpotTokens` and `generatePenpotComponents` generate the code into the build directory
  before Kotlin compiles it.

Penpot needs an access token in the `PENPOT_ACCESS_TOKEN` environment variable or Gradle property.
Without it, the update and the check tasks are skipped, except in CI, where they fail.
