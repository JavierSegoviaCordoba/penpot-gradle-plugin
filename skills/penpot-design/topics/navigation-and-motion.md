# Navigation and motion

Read it before linking screens, and before saying that the generated app moves as it should.

## Links: every click says where it goes

**Every click has one answer, and the design says it.** The generator does not guess it, and it does not take a click without an answer as a doubt: a build that skips them has buttons that do nothing, and nobody sees them.

| The click… | Write in the design | Example |
|---|---|---|
| goes to a screen | a prototype link, or `@navigate: <screen>` in the name of the clicked layer | `pay @navigate: Payments` |
| goes to a screen in one of its states | `@navigate: <screen> @state: <state>`. A prototype link to the board of a state means the same, with no mark | `retry @navigate: Payments @state: Failed` |
| leaves the app and comes back | `@external: <where>` and a prototype link to the screen it comes back to | `help @external: Help center` |
| leaves the app for good | `@external: <where>` without a link; it is only reported | `terms @external: Terms` |
| goes to a screen that is not drawn yet | `@missing`, or `@missing: <screen>` with its name | `refund @missing: Refunds` |
| does something that is not a screen (it closes, sends, copies…) | `@action`, or `@action: <what it does>`; the text goes to the code as its documentation. Never on the root of a component: write it where the button is used | `copy @action: copies the code` |

Marks of a board, after its width:

| Board | Write | Example |
|---|---|---|
| A screen or overlay that the app opens from outside (start, deep link, a push) | `@entry`, or `@entry: <text>` | `Orders [wide] @entry` |
| A state of a screen. Its screen is the name without the last ` · X` | `@state`, or `@state: <screen>` | `Payments · Failed [wide] @state` |

Rules:

1. A mark goes in the name of the clicked layer, in a copy too, and in the annotation of a main. Several marks fit in one name: the free text of a mark ends where the next one starts.
2. Switches, checkboxes, radios and text fields need no mark. A row of a list has **its own** link: nothing is deduced from the rows beside it. Tabs are the exception: a group where none has a link nor a mark is taken as options of the same screen, and the report lists it; if one has a link, all need one.
3. A click says only its usual way. Another outcome (it goes back with an error to show, it opens a screen with something on) is a `@state`, not a second link.
4. A screen or overlay that no click opens is marked `@entry` or `@state`.
5. A state keeps the links of its screen on the clicks that it shows too. A copied board often loses them: compare it with the original after copying.
6. A component whose rows are sometimes clicked and sometimes not has both variants: the clicked one marked `@clickable`, the other without it. A copy of the one that is not clicked has no link; with one, it is a fault.
7. After moving or renaming a board, click its links again.
8. A screen with a narrow and a wide board has the same links in both. `submit` linked only in the wide one is a button that does nothing on a phone.

### What the build says

Faults (with `strict()`, and in every release build, they fail it; without it they are warnings): a click without link or mark; a link or `@navigate` to a screen that does not exist; `@state: X` on a screen that has no `X`; `@navigate` with the name of a state board; a screen that no click opens and has no `@entry`; a `@state` board whose screen does not exist; a state that lost a link of its screen; marks that contradict each other (`@action` with a link, `@missing` with a link…); `@missing: X` when `X` exists (use `@navigate`).

Only reported: `@external` without return, and the states that no click opens. Screens still missing are in the report, each once with the clicks that ask for them. While the design is not finished, `screens { allowsMissing() }` or `-Ppenpot.allowMissing=true` makes `@missing` only a line in the report; it never lets anything else pass.

### Check

- [ ] Every click of every screen, in both widths, has a link or a mark. The report says `0` clicks without a link nor mark.
- [ ] Every screen is opened by a click, or is marked `@entry` or `@state`.
- [ ] The report of missing screens is read, and each one is either drawn or planned.

*Example: the list of an `Orders` screen has five rows. Four have a link to `Payments`; the fifth, a refund, was left without. The generator does not deduce that it goes to `Payments` as its sisters do: it fails with `` `rows › item` has no link nor mark `` and the fifth is marked `@missing: Refunds`.*

## Motion: the default needs no marks

What moves depends on the kind of link:

| From -> to | Motion |
|---|---|
| Menu entry, tab or segment | Cross-fade of what changes. The menu, the top bar and the tabs stay still |
| Another screen, as a detail: what was clicked is not in the new one | It comes in from the side; going back undoes it |
| Sheet | Slides up from the bottom; the dark behind it fades |
| Dialog | Fades |
| Panel or drawer | Slides in from the side where it stays, and out to the same side; the dark behind it fades |

- To have another one, set the animation of the link in the Penpot prototype.
- What stays the same in two screens must be **the same component, with the same texts, in the same place and with the same size**. If the top bar is 2 px lower in one of them, it is not the same one: it fades out and in again, and that is seen as a blink.
- The chosen tab is a variant of the same component, not another drawing.
- With the animations of the system turned off, nothing moves.

See the README of the plugin for what your version generates. If it does not generate a motion of this table, that is missing in the plugin: do not invent marks in the design for it.

## Check

Open the generated app and go through the menu, the tabs, one detail and back, one sheet and one dialog. Look for: nothing moves, an empty instant, the menu blinks, the strip of tabs jumps back to the start.
