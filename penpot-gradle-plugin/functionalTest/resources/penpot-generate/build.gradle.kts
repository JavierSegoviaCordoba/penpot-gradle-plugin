plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    id("com.javiersc.penpot")
}

group = "com.example"

kotlin { //
    jvm()
}

penpot {
    fileId("00000000-0000-0000-0000-000000000001")
    packageName("com.example.design")
    name("Sample")
    material3 {
        dark(group = "Mode", theme = "Dark")
        color("color.danger", slot = "error")
    }
    components()
    screens {
        files("00000000-0000-0000-0000-000000000002")
        files("00000000-0000-0000-0000-000000000003")
        strings {}
    }
}
