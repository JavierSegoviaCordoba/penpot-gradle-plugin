# Working on the Penpot Gradle Plugin

It reads a Penpot design and generates Compose code: the theme, the components, the screens and their tests. The [README](README.md) says what it does, and is
its only reference.

## Read first

| You are going to | Read |
|---|---|
| Change the plugin, or review what it generates | [`skills/penpot-generator`](skills/penpot-generator/SKILL.md) |
| Touch a design, or say that a fault is of the design | [`skills/penpot-design`](skills/penpot-design/SKILL.md), and the guide of its topic |
| Read or write a Penpot file from a program | The skill of [penpot-cli](https://github.com/JavierSegoviaCordoba/penpot-cli/blob/main/skills/penpot-cli/SKILL.md) |
| Say what the layers mean | The skill of [Penpot Blueprint](https://github.com/JavierSegoviaCordoba/penpot-blueprint/blob/main/skills/penpot-blueprint/SKILL.md) |

## Build and test

```sh
./gradlew :penpot-gradle-plugin:test              # unit tests
./gradlew :penpot-gradle-plugin:integrationTest   # the plugin applied to a project, without running it with Gradle
./gradlew :penpot-gradle-plugin:functionalTest    # a real build: the slowest ones
./gradlew applyFormat                             # the format
./gradlew fixChecks                               # the format, and what the checks can mend
./gradlew build                                   # everything: before saying that it is finished
```

One class or one test: `--tests "*PenpotBlueprintTest*"`. A new test goes in the first of the three kinds that can see the fault.

## Structure

In `penpot-gradle-plugin/main/kotlin/com/javiersc/penpot/gradle/plugin`:

| | |
|---|---|
| `PenpotExtension.kt` | `penpot { … }`, what a project configures |
| `tasks/` | The tasks, one in each file |
| `internal/register*.kt`, `internal/configure*.kt` | How the tasks and Kotlin are joined |
| `internal/Penpot*.kt` | The reading of the design and the code that comes out, with a file for each thing that they do |
| `internal/rules/` | The checks of a design, one in each file, and the list of them |
| `internal/blueprint/` | What Penpot Blueprint says, as the typed facts (`PenpotFact`) that the rest reads |
| `internal/inspector/` | The inspector of the design that `-Ppenpot.inspector=true` adds to the app: its code, one piece in each file, and its links |

The versions are in `gradle/libs.versions.toml`, and the build is configured with [Hubdle](https://github.com/JavierSegoviaCordoba/hubdle).

## Rules

1. **Nothing of a real design**: no name, id, text or size, in the code, the tests, the docs or the commits. Examples are invented, as `Orders` and John Doe.
2. **Never silent, and only general fixes.** The rest of the rules are in the skill of the generator.
3. **A test that fails first**, with a small invented design.
4. **One rule in each file.** Do not make the big files bigger: a new rule has its own, a file is about 500 lines at most, and what several tests use goes in a `*Fixture.kt`.
5. **Look at the `server` of a project before running its Penpot tasks** with a token: the token is sent there.
6. A change that is seen from outside updates the README, [CHANGELOG.md](CHANGELOG.md) and, if a designer or who changes the plugin can avoid the fault, its skill.
7. Everything in English, with LF at the end of the lines. Do not edit what is generated.
