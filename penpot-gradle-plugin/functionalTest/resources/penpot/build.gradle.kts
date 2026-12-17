plugins {
    kotlin("multiplatform")
    id("com.javiersc.penpot")
}

group = "com.example"

kotlin { //
    jvm()
}

penpot {
    fileId("00000000-0000-0000-0000-000000000000")
    packageName("com.example.design")
    name("Sample")
    material3()
    components {
        customMarks("heatmap")
        strict()
    }
}
