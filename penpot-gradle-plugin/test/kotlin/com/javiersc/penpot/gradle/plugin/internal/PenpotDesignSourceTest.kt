package com.javiersc.penpot.gradle.plugin.internal

import com.javiersc.penpot.gradle.plugin.PenpotScreenFile
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Board
import com.javiersc.penpot.gradle.plugin.internal.ClickedDesignFixture.Button
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test

/** What is read of the Penpot files of a design, which aren't kept. */
internal class PenpotDesignSourceTest {

    private val directory: File = createTempDirectory("design").toFile()

    @AfterTest
    fun delete() {
        directory.deleteRecursively()
    }

    @Test
    fun `the parts of a design are read and its files are left 1`() {
        val folder = PenpotDesignFolder(directory)
        folder.write(
            listOf(
                PenpotDesignFolder.Entry("library", "Library", "library.json"),
                PenpotDesignFolder.Entry("shop", "Shop", "shop.json"),
            )
        )
        folder.jsonFile("library").writeText(ClickedDesignFixture.library())
        folder
            .jsonFile("shop")
            .writeText(ClickedDesignFixture.file("Shop", Board("Orders [wide]", Button("pay"))))
        val source: PenpotDesignSource =
            PenpotDesignSource.read(
                folder = folder,
                files =
                    PenpotDesignFiles(
                        library = "library",
                        hasComponents = true,
                        screens = listOf(PenpotScreenFile("shop")),
                        drawings = PenpotDrawingGroups(),
                    ),
            )!!
        source.screens!!
            .objects("screens")
            .map { it.string("screen") }
            .shouldContainExactly("Orders")
        source.components!!.child("components")!!.keys.shouldContain("Actions / button")
        source.places.getValue("shop").boards.keys.shouldContainExactly("Orders" to "wide")
        source.blueprint.files.keys.shouldBeEmpty()
    }
}
