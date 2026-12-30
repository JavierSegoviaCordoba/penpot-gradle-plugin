package com.javiersc.penpot.gradle.plugin.internal.cli

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlinx.serialization.KSerializer

/** The answers of `penpot-cli`, which are read whole or fail. */
internal class CliAnswerTest {

    private val writes: KSerializer<CliWriteOutcome> = CliWriteOutcome.serializer()

    private fun fix(outcome: String, format: Int = 1): String =
        """{ "format": $format, "command": { "type": "fix" }, "outcome": $outcome }"""

    private fun failureOf(text: String): String =
        shouldThrow<CliFormatException> { CliAnswer.read(text, writes) }.message.orEmpty()

    @Test
    fun `an answer is read, also with a field that is new 1`() {
        CliAnswer.read(fix("""{ "type": "saved", "job": "job-1", "new": [1] }"""), writes)
            .shouldBe(CliAnswer(CliCommand.Fix, CliWriteOutcome.Saved("job-1")))
    }

    @Test
    fun `a field that isn't there and a type that isn't known fail with their name 1`() {
        failureOf(fix("""{ "type": "saved" }""")).shouldContain("'job'")
        failureOf(fix("""{ "type": "half-saved" }""")).shouldContain("half-saved")
        failureOf("""{ "format": 1, "outcome": { "type": "saved", "job": "job-1" } }""")
            .shouldContain("'command'")
    }

    @Test
    fun `the format is looked at before the rest 1`() {
        failureOf(fix("{}", format = 2))
            .shouldBe("it has the format 2, and this plugin reads the 1: use a newer Penpot plugin")
        failureOf(fix("{}", format = 0))
            .shouldBe("it has the format 0, and this plugin reads the 1: use a newer penpot-cli")
        listOf("", "Fixed", """{ "state": "SAVED", "job": "job-1" }""").forEach {
            failureOf(it).shouldContain("it is not an answer with the format 1")
        }
    }

    @Test
    fun `each problem of a picture says what it is of 1`() {
        val answer: CliAnswer<CliPicturesOutcome> =
            CliAnswer.read(
                """
                { "format": 1, "command": { "type": "picture" }, "outcome": {
                  "type": "partial", "pictures": [], "untranslated": [], "unfit": [],
                  "problems": [
                    { "type": "token-without-value", "combination": { "type": "as-saved" },
                      "token": "color.ink", "why": "a loop" },
                    { "type": "not-painted", "board": { "id": "a", "name": "Home" },
                      "why": "a drawing" } ] } }
                """,
                CliPicturesOutcome.serializer(),
            )
        (answer.outcome as CliPicturesOutcome.Partial)
            .problems
            .map(CliPictureProblem::text)
            .shouldBe(listOf("the token `color.ink`: a loop", "the board `Home`: a drawing"))
    }

    @Test
    fun `only what is written, or was already so, isn't a failure 1`() {
        val error = CliError("no answer", listOf("Library", "Shop"))
        CliWriteOutcome.Saved("job-1").failure.shouldBe(null)
        CliWriteOutcome.NothingToChange.failure.shouldBe(null)
        CliWriteOutcome.NothingWritten(error)
            .failure
            .shouldBe("Nothing is written: no answer\n  - Library\n  - Shop")
        CliWriteOutcome.PartlySaved("job-1", listOf(CliLeftOut("Card", "It is locked")))
            .failure
            .shouldBe(
                "Only a part is written, in the job `job-1`. What isn't:\n  - Card: It is locked"
            )
        listOf(
                CliWriteOutcome.DryRun,
                CliWriteOutcome.WouldBeRefused(error),
                CliWriteOutcome.JobNotWritten("job-1", error),
                CliWriteOutcome.RolledBack("job-1", error),
                CliWriteOutcome.RollbackFailed("job-1", error),
                CliWriteOutcome.NotKnown(error),
            )
            .forEach { it.failure.orEmpty().isNotEmpty().shouldBe(true) }
    }
}
