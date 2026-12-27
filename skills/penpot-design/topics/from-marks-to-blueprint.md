# Moving from marks to Blueprint

The generated code must be the same before and after. If it is not, know why for each file.

## Order

1. **Save a version** of each file before writing: `penpot-cli tag "before Blueprint" "Shop/Library" "Shop/App"` does it in all of them or in none.
2. **Generate, and keep a copy** of `build/generated/penpot` out of the build.
3. **List the marks** of names and annotations, by kind. Each one has its part, in the [README](https://github.com/JavierSegoviaCordoba/penpot-gradle-plugin#penpot-blueprint). One without a part stops the work: ask, do not drop it.
4. **The library first**, then each file that uses it, one by one, after `penpot-cli update`.
5. **In one write, the data goes in and its mark goes out.** An annotation keeps its free text. Try it with `--dry`.
6. **Generate again and compare** the two folders, file by file. Compile it.
7. List the screens in the library if there are clicks between files: `penpot-cli blueprint screens "Shop/Library" "Shop/App"`.

## What goes wrong

- **Renaming a layer breaks what names it.** With `list`, `cells[]` becomes `cells`, and a rule that lets the copies keep the width of the columns of `cells[]` does nothing any more: the next update makes all the columns equal. Before renaming, look for the old name in the rules of `penpot-cli` (`PENPOT_CLI_RULES`), in scripts and in the code, and make them take both names.
- **Clicks that seem to do nothing.** Many have their link in the prototype. Count only the ones that `fixes --from blueprint` says.
- **Boards without `[wide]` nor `[narrow]`** were skipped. If they get a `screen` they are generated; if they are not screens, say `screen` as `null`.
- **Words that a copy writes over a fixed text.** Look at them: an amount or a name of a person is data, and must not end in the strings to translate.
- **Fewer screens, and a green build.** Count screens and components before and after; do not trust that it compiles.

*Example: a library was moved and the code was equal but for some buttons, that now say to a screen reader that they are buttons. That is a known cause. A screen that is missing is not.*

## Check

- Files of the generated code that are different: 0, or each one with its cause.
- Marks left in names and annotations: 0.
- Layers that moved or changed size: 0.
- `penpot-cli check` of each file finds nothing new.

Before running a task of the generator, look at which server the project says: see [the tasks of Gradle](../../penpot-generator/SKILL.md#the-tasks-of-gradle).
