plugins {
    kotlin("multiplatform")
    id("com.javiersc.penpot")
}

group = "com.example"

kotlin { //
    jvm()
}

penpot {
    // The test writes the address of its server in `penpot.server`
    server(providers.gradleProperty("design.server").get())
    fileId("00000000-0000-0000-0000-000000000000")
    packageName("com.example.design")
    name("Sample")
    material3()
}
