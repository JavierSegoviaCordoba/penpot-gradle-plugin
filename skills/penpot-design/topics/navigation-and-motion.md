# Navigation and motion

Read it before linking screens, and before saying that the generated app moves as it should.

## Links: every click says where it goes

**Every click has one answer, and the design says it.** The generator does not guess it, and it does not take a click without an answer as a doubt: a build that skips them has buttons that do nothing, and nobody sees them.

| The click… | `penpot-cli blueprint click "Shop/App" <layer> …` |
|---|---|
| goes to a screen | a link of the prototype, or `--screen Payments` |
| goes to a screen in one of its states | a link or `--screen` to the board of that state |
| leaves the app and comes back | `--outside "Help center" --back Orders` |
| leaves the app for good | `--outside "Terms"`; it is only reported |
| opens a web | `--link https://example.com` |
| goes to a screen that is not drawn yet | `--missing Refunds` |
| does something that is not a screen (it closes, sends, copies…) | `--action "Copies the code"`; the words go to the code as its documentation. Never on the root of a component: say it where the button is used |

What a board is:

| Board | In Blueprint |
|---|---|
| A screen or overlay that the app opens from outside (start, deep link, a push) | `outside` of its `screen`: *Opened from outside*, and by what |
| A state of a screen | `penpot-cli blueprint state "Shop/App" "Payments failed" Failed --of Payments` |
| Not a screen: icons, notes | `penpot-cli blueprint set "Shop/App" "Icons" screen null` |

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
11. What a screen shows until its data arrives is a board too: the same menu and bars, the title as data, and the loading component in the place of the content. One board for the screens with a way back and another for the rest are enough for all of them.
12. What ended and is only read (sold, refused, closed) is another board without its buttons, not the open one with buttons that do nothing.

### What the build says

Its messages name the parts of Blueprint: `click.action` is a click that is an action, and `screen.state` the state of a board.

Faults (they fail every build; with `strict(false)` or `-Ppenpot.boxes=true` they are warnings): a click without an answer, or that Blueprint has as `undecided` and has no link; a click to a board that is not a screen; a link to a screen that does not exist, or to a state that its screen does not have; a screen that no click opens and nothing outside does; a state whose screen does not exist; a state that lost a link of its screen; a click that does two things, as an action with a link; a click to a screen *not drawn yet* that is already drawn.

Only reported: the clicks that leave the app without return, and the states that no click opens. Screens still missing are in the report, each once with the clicks that ask for them. While the design is not finished, `screens { allowsMissing() }` or `-Ppenpot.allowMissing=true` makes them only a line in the report; it never lets anything else pass.

### Check

- [ ] Every click of every screen, in both widths, has an answer. The report says `0` clicks that go nowhere, and `penpot-cli fixes "Shop/App" --from blueprint` no *Clicks that do nothing*.
- [ ] Every screen is opened by a click, or is a state, or says what opens it from outside.
- [ ] The report of missing screens is read, and each one is either drawn or planned.

*Example: the list of an `Orders` screen has five rows. Four have a link to `Payments`; the fifth, a refund, was left without. The generator does not deduce that it goes to `Payments` as its sisters do: it fails with `` `rows › item` goes nowhere `` and the fifth says that it goes to a screen that is not drawn yet, `Refunds`.*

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
