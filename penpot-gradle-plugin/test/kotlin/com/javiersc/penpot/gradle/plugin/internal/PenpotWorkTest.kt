package com.javiersc.penpot.gradle.plugin.internal

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.test.Test

/** What is told when the work with some of the files of a design fails. */
internal class PenpotWorkTest {

    @Test
    fun `the values are in the order of what they are of 1`() {
        PenpotWork.InOrder.each(listOf(3, 1, 2)) { it * 2 }.shouldContainExactly(6, 2, 4)
    }

    @Test
    fun `the faults of all the files are told together and in order 1`() {
        shouldThrow<PenpotGenerationException> {
                PenpotWork.InOrder.each(listOf("a", "b", "c")) {
                    if (it != "b") penpotFail("$it is wrong")
                }
            }
            .messages
            .shouldContainExactly("a is wrong", "c is wrong")
    }

    @Test
    fun `any other failure goes before, and nothing is done after it 1`() {
        val done: MutableList<String> = mutableListOf()
        shouldThrow<IllegalStateException> {
                PenpotWork.InOrder.each(listOf("a", "b", "c")) {
                    done += it
                    if (it == "a") penpotFail("$it is wrong")
                    error("no connection for $it")
                }
            }
            .message
            .shouldBe("no connection for b")
        done.shouldContainExactly("a", "b")
    }
}
