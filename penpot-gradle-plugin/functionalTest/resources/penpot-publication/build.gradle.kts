plugins {
    kotlin("multiplatform")
    `maven-publish`
    id("com.javiersc.penpot")
}

group = "com.example"

version = "1.0.0"

kotlin { //
    jvm()
}

penpot {
    fileId("00000000-0000-0000-0000-000000000000")
    packageName("com.example.design")
    name("Sample")
    components()
    testing { components() }
}
