package com.javiersc.penpot.gradle.plugin

import java.io.File

/**
 * A program that takes the place of `penpot-cli` in the tests: it writes what it is asked in
 * `calls.txt`, and answers what the test says in `answer.json` (the faults), `fix.txt` (what `fix`
 * prints) and `exit.txt` (the exit code, by command, as `fix=2`).
 */
internal class FakeCli(private val directory: File) {

    init {
        directory.mkdirs()
        directory.resolve("main.mjs").writeText(Program)
    }

    /** The path to give to the `penpot.cli` property. */
    val main: String
        get() = directory.resolve("main.mjs").path

    /** What the tasks asked, a call by line, as `fix --design /x --only a,b`. */
    fun calls(): List<String> =
        directory.resolve("calls.txt").takeIf(File::exists)?.readLines().orEmpty()

    /** What `fixes` leaves in `faults.json`. */
    fun faults(json: String) {
        directory.resolve("answer.json").writeText(json)
    }

    /** What `fix` prints. */
    fun fixSays(text: String) {
        directory.resolve("fix.txt").writeText(text)
    }

    /** Makes a command end with [code]. */
    fun exits(command: String, code: Int) {
        val file: File = directory.resolve("exit.txt")
        file.appendText("$command=$code\n")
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
            const exits = Object.fromEntries(
              (read('exit.txt') ?? '').split('\n').filter(Boolean).map((line) => line.split('=')),
            )
            const command = args[0]
            if (command === 'fixes') {
              const out = args[args.indexOf('--out') + 1]
              fs.mkdirSync(out, { recursive: true })
              fs.writeFileSync(path.join(out, 'faults.json'), read('answer.json') ?? '[]')
              for (const picture of JSON.parse(read('answer.json') ?? '[]')
                .flatMap((fault) => Object.values(fault.before ?? {}).concat(Object.values(fault.after ?? {})))) {
                fs.mkdirSync(path.dirname(path.join(out, picture)), { recursive: true })
                fs.writeFileSync(path.join(out, picture), 'picture')
              }
            }
            if (command === 'fix') console.log(read('fix.txt') ?? 'Fixed. To undo it: `penpot-cli undo job-1`')
            if (exits[command]) {
              console.error('The command ' + command + ' failed on purpose')
              process.exit(Number(exits[command]))
            }
            """
                .trimIndent()
    }
}
