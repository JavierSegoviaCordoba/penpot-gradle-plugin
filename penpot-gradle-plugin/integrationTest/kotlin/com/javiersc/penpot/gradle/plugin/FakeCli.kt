package com.javiersc.penpot.gradle.plugin

import java.io.File

/**
 * A program that takes the place of `penpot-cli` in the tests: it writes what it is asked in
 * `calls.txt`, and answers the outcome that the test says for each command, in the envelope of the
 * real one.
 */
internal class FakeCli(private val directory: File) {

    init {
        directory.mkdirs()
        directory.resolve("main.mjs").writeText(Program)
    }

    /** The path to give to the `penpot.cli` property. */
    val main: String
        get() = directory.resolve("main.mjs").path

    /**
     * What the tasks asked, a call by line, as `fix --design /x --only a,b`, without the `--json`
     * that all of them have and without the `version` that goes before what writes.
     */
    fun calls(): List<String> =
        directory
            .resolve("calls.txt")
            .takeIf(File::exists)
            ?.readLines()
            .orEmpty()
            .filter { it != "version --json" }
            .map { it.removeSuffix(" --json") }

    /** Makes a [command] answer an [outcome], and end with [code]. */
    fun answers(command: String, outcome: String, code: Int = 0) {
        directory.resolve("$command.json").writeText(outcome)
        exits(command, code)
    }

    /** Makes a [command] print [text] as it is, and end with [code]. */
    fun prints(command: String, text: String, code: Int = 0) {
        directory.resolve("$command.txt").writeText(text)
        exits(command, code)
    }

    private fun exits(command: String, code: Int) {
        directory.resolve("$command.exit").writeText("$code")
    }

    private companion object {
        val Program: String =
            """
            import fs from 'node:fs'
            import path from 'node:path'
            import { fileURLToPath } from 'node:url'

            const here = path.dirname(fileURLToPath(import.meta.url))
            const args = process.argv.slice(2)
            fs.appendFileSync(path.join(here, 'calls.txt'), args.join(' ') + '\n')
            const read = (name) => {
              const file = path.join(here, name)
              return fs.existsSync(file) ? fs.readFileSync(file, 'utf8') : null
            }
            const saved = { type: 'saved', job: 'job-1', files: [], fixed: [], left: [], pieces: [] }
            const usual = {
              fix: saved,
              undo: saved,
              fixes: { type: 'complete', faults: [] },
              version: { type: 'complete', version: '1.0.0' },
            }
            const command = args[0]
            const own = read(command + '.json')
            const outcome = own ? JSON.parse(own) : usual[command]
            // The pictures that the answer names, wherever they are
            const pictures = (value) =>
              value && typeof value === 'object'
                ? Object.values(value).flatMap(pictures)
                : String(value).endsWith('.png') ? [value] : []
            if (args.includes('--out')) {
              const out = args[args.indexOf('--out') + 1]
              for (const picture of pictures(outcome)) {
                fs.mkdirSync(path.dirname(path.join(out, picture)), { recursive: true })
                fs.writeFileSync(path.join(out, picture), 'picture')
              }
            }
            if (args.includes('--themes')) {
              fs.copyFileSync(args[args.indexOf('--themes') + 1], path.join(here, 'themes.json'))
            }
            console.error('doing ' + command)
            console.log(
              read(command + '.txt') ??
                JSON.stringify({ format: 1, command: { type: command }, outcome }),
            )
            process.exitCode = Number(read(command + '.exit') ?? 0)
            """
                .trimIndent()
    }
}
