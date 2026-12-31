import java.time.Duration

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
}

tasks.named("penpotUndo") { //
    // Node has to start and say something before it, also in a slow computer
    timeout.set(Duration.ofSeconds(20))
}

val strict: Provider<List<Boolean>> =
    penpot.components.strict.zip(penpot.screens.strict) { components, screens ->
        listOf(components, screens)
    }

tasks.register("strict") { //
    val strict: Provider<List<Boolean>> = strict
    doLast { println("strict: ${strict.get()}") }
}
