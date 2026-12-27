# Navigation and motion

Read it before linking screens, and before saying that the generated app moves as it should.

## Links: every click says where it goes

**Every click has one answer, and the design says it.** The generator does not guess it, and it does not take a click without an answer as a doubt: a build that skips them has buttons that do nothing, and nobody sees them.

| The click… | In Blueprint, `penpot-cli blueprint click "Shop/App" <layer> …` | Without Blueprint, in the name of the layer |
|---|---|---|
| goes to a screen | a link of the prototype, or `--screen Payments` | the same link, or `pay @navigate: Payments` |
| goes to a screen in one of its states | a link or `--screen` to the board of that state | the same link, or `retry @navigate: Payments @state: Failed` |
| leaves the app and comes back | `--outside "Help center" --back Orders` | `help @external: Help center`, and a link to the screen it comes back to |
| leaves the app for good | `--outside "Terms"`; it is only reported | `terms @external: Terms` |
| opens a web | `--link https://example.com` | `site @action: opens https://example.com` |
| goes to a screen that is not drawn yet | `--missing Refunds` | `refund @missing: Refunds`, or `@missing` |
| does something that is not a screen (it closes, sends, copies…) | `--action "Copies the code"`; the words go to the code as its documentation | `copy @action: copies the code`. Never on the root of a component: write it where the button is used |

What a board is:

| Board | In Blueprint | Without Blueprint, after its width |
|---|---|---|
| A screen or overlay that the app opens from outside (start, deep link, a push) | `outside` of its `screen`: *Opened from outside*, and by what | `Orders [wide] @entry`, or `@entry: <text>` |
| A state of a screen | `penpot-cli blueprint state "Shop/App" "Payments failed" Failed --of Payments` | `Payments · Failed [wide] @state`: its screen is the name without the last ` · X`, or `@state: <screen>` |
| Not a screen: icons, notes | `penpot-cli blueprint set "Shop/App" "Icons" screen null` | A name without `[wide]` nor `[narrow]` |

Rules:

1. **A link of the prototype already decides a click**, when it goes to a screen or back. Do not say it in Blueprint too. The links of the prototype only go to boards of the same page: for another page or another file, say it in Blueprint.
2. The clicks to screens of other files need those screens listed in the library: `penpot-cli blueprint screens "Shop/Library" "Shop/App"`.
3. What a click does is said in the clicked layer, in a copy too. A component says that it is clicked; where it goes, only if all of its copies go there.
4. Switches, checkboxes, radios and text fields need nothing more. A row of a list has **its own** answer: nothing is deduced from the rows beside it. Tabs are the exception: a group where none has an answer is taken as options of the same screen, and the report lists it; if one has it, all need one.
5. A click says only its usual way. Another outcome (it goes back with an error to show, it opens a screen with something on) is a state, not a second link.
6. A screen or overlay that no click opens is a state, or something outside opens it, and says so.
7. A state keeps the links of its screen on the clicks that it shows too. A copied board often loses them: compare it with the original after copying.
8. A component whose rows are sometimes clicked and sometimes not has both variants: the clicked one with a `click`, the other without it. A copy of the one that is not clicked has no link; with one, it is a fault.
9. After moving or renaming a board, click its links again. Blueprint follows a board by its id: `penpot-cli fix "Shop/App" --from blueprint` puts its new name. One that was deleted and drawn again is another board.
10. A screen with a narrow and a wide board has the same links in both. `submit` linked only in the wide one is a button that does nothing on a phone.

### What the build says

Its messages name the marks, also in a design with Blueprint: the table above says what each one is there.

Faults (with `strict()`, and in every release build, they fail it; without it they are warnings): a click without an answer, or that Blueprint has as `undecided` and has no link; a click to a board that is not a screen; a link or `@navigate` to a screen that does not exist; `@state: X` on a screen that has no `X`; `@navigate` with the name of a state board; a screen that no click opens and has no `@entry`; a `@state` board whose screen does not exist; a state that lost a link of its screen; marks that contradict each other (`@action` with a link, `@missing` with a link…); `@missing: X` when `X` exists (use `@navigate`).

Only reported: `@external` without return, and the states that no click opens. Screens still missing are in the report, each once with the clicks that ask for them. While the design is not finished, `screens { allowsMissing() }` or `-Ppenpot.allowMissing=true` makes `@missing` only a line in the report; it never lets anything else pass.

### Check

- [ ] Every click of every screen, in both widths, has an answer. The report says `0` clicks without a link nor mark, and `penpot-cli fixes "Shop/App" --from blueprint` no *Clicks that do nothing*.
- [ ] Every screen is opened by a click, or is a state, or says what opens it from outside.
- [ ] The report of missing screens is read, and each one is either drawn or planned.

*Example: the list of an `Orders` screen has five rows. Four have a link to `Payments`; the fifth, a refund, was left without. The generator does not deduce that it goes to `Payments` as its sisters do: it fails with `` `rows › item` has no link nor mark `` and the fifth says that it goes to a screen that is not drawn yet, `Refunds`.*

## Motion: the default needs nothing said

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

See the README of the plugin for what your version generates. If it does not generate a motion of this table, that is missing in the plugin: do not invent something in the design for it.

## Check

Open the generated app and go through the menu, the tabs, one detail and back, one sheet and one dialog. Look for: nothing moves, an empty instant, the menu blinks, the strip of tabs jumps back to the start.
