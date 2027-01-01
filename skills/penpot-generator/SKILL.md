---
name: penpot-generator
description: Rules for changing the Penpot Gradle Plugin (the generator that turns Penpot designs into Compose code) and for reviewing what it generates. Read it before fixing a generated screen, before changing the generator, before saying that a fault belongs to the design, and before handing a generated app to someone.
---

# Working on the generator

The teams that use the plugin cannot mend it. So a wrong screen without a warning is the worst fault there is: worse than a build that fails.

For the design itself, read [`penpot-design`](../penpot-design/SKILL.md) and the guide of its topic.

## Rules that are never broken

1. **Never silent.** What the generator does not understand, ignores or approximates is a warning or a failure with the screen, the layer, the value, and what to do. A left out margin, opacity or alignment counts.
2. **General fixes only.** No name, id, size or text of a project in the plugin, nor a condition that only one design meets.
3. **First whose fault it is**, with the value in Penpot and the value in the app side by side. If Penpot has it right, it is the generator's. Do not change the design to hide it.
4. **Generated code is not edited by hand**, and the downloaded design neither. What a trial adds on top of the download is listed and said.
5. **One fault costs one piece, not the screen.** It is drawn as a crossed box in its place, and the warning names the one cause, not its consequences.
6. **Good behaviour is the default.** Hover, press, focus and transitions work with nothing said in the design. Only something different from the default is said.
7. **Only Blueprint says what a design means**: its data, from [Penpot Blueprint](https://github.com/JavierSegoviaCordoba/penpot-blueprint). Nothing is read from an annotation, and nothing of a name is what the layer means: `Support @ Acme` is only a name.
8. **Everything in English**: code, comments, generated code, warnings, docs and these guides. Another language is only in test data that needs it.

## Order for a fault

1. Write the test that fails, with a small invented design.
2. Mend the rule, not the case.
3. Look for the same fault in all the screens and count: how many before, how many after.
4. Compare all the generated code of a real design, `build/generated/penpot`, with the one of before: each file that changed has a known cause. Then look at the pictures again, narrow and wide, light and dark: a mend often breaks a neighbour.
5. Compare again from the base: tokens, pictures, components, screens (see [Comparing with the app](../penpot-design/topics/comparing-with-the-app.md)).
6. Run all the tests, the checks and the full build. Only then it is mended.
7. Write down the lesson: in the table below, and in the guide of its topic if a designer can avoid it. Update the README if what the plugin does has changed.
8. If it was mended in the design by hand, decide if it is an automatic fix, with the table *A fault mended by hand is a fix that is missing, or a decision* of [`penpot-design`](../penpot-design/SKILL.md).

## Blueprint inside

- `internal/blueprint` reads the data, `BlueprintPart`, and gives what each layer says as typed facts, `PenpotFact`, which go with the layer to the rest of the generator. There is no text to read again: a rule asks for a fact. A new rule goes in the generator, not there.
- Data that cannot be read is an error with its layer and why. What Blueprint can say and the code does not do is a warning if the code does something near it, and a fault if it is lost.
- A new part needs its fact, with what it is called in Blueprint in `said`, its row in the table of the README, and a test with a design that says it.
- **A message speaks as Blueprint**: `room.lines: 2`, never the name of a class. `PenpotFact.said` writes it.

## What it has to do, by topic

The guides of `penpot-design` say what is right for the one who draws. This is what the generator owes them:

| Topic | The generator |
|---|---|
| Hover, press, focus | Follows every row of *What a right hover looks like* in [Clicks and hover](../penpot-design/topics/clicks-and-hover.md). Only the inner layer reacts. A link over layers that are clicked is a warning that says where it should go |
| Motion | Gives the table of [Navigation and motion](../penpot-design/topics/navigation-and-motion.md) with nothing said in the design. What is equal in both screens does not move or blink. An app can replace it |
| Overlays | Follows the table of [Dialogs, sheets, panels and floating menus](../penpot-design/topics/overlays-and-menus.md): closes outside and with Escape, one dark behind, steps that change in place. An overlay with no way out, or a close button without a link, is a warning. A floating menu opens next to what opens it, never as a page. A dialog or sheet takes the height of its content |
| Navigation | Every click answers: a link of the prototype, or what Blueprint says, as in [Navigation and motion](../penpot-design/topics/navigation-and-motion.md). A click without answer, a target that does not exist, a screen that nothing opens and a state that lost a link of its screen are faults of the strict build, never a doubt of the report. The screens that are missing, the exits that do not come back and the states that no click opens are reported. `allowsMissing` only lets the clicks to a screen not drawn yet through. A screen under construction answers only for the clicks that its code has. A variant that is not clicked has no hover, pointer, focus nor callback |
| Going back | A link to a screen that is already open goes back to it. It does not put a second one on top |
| Copies | A swapped copy arrives with its own size, style, alignment, opacity and blur |
| Texts | Same start and end as in Penpot: the alignment comes with the style |
| Room of a text | Every text is the base text, `<Theme>BaseText`, and never one of Compose: it ends with an ellipsis, or gets smaller and then takes more lines. No letter is lost without a sign of it, and none of an amount |
| Pictures | Same pixels: masks, several sizes and loose pictures too. The shadow of a picture is drawn, as its glow if the design says one, or it is a warning |
| Margins | A negative margin is applied or it is a warning |
| Names | A button takes its name from what is seen, never from a hidden layer. A clicked layer without words says what it is to a screen reader, or it is in the report |
| Boards | One that Blueprint says that is not a screen is skipped, whatever its name is, but not the components in it |
| Inspector | Nothing of it is in a build without `-Ppenpot.inspector=true`, only the call that draws the app: the rest of the code is equal, byte by byte. With it, each composable of a component, and each board of a screen, says once what it is |

## The tasks of Gradle

1. A task takes the output of another one as its input, or gives its own to a source set. Not `dependsOn`.
2. Only one task downloads the design. The others read what it left, and work without a connection.
3. Nothing of the design is committed: the design tool is the source.
4. Gradle never caches a task that fails. The one that works writes what it found and does not fail for it; another one reads it and fails. So the slow part is cached also when there are faults.
5. A task that writes in the design is never cached and never runs with `check`, `build` or a sync.
6. To know if a file has changed, send the `ETag` of the last download in `If-None-Match`: without changes the answer is a 304 in some milliseconds. A request without it, also a `HEAD`, makes the server prepare the whole file.
7. **Look at the server before running a task with a token.** `penpotDownload`, and everything that needs it, sends `PENPOT_ACCESS_TOKEN` to the `server` of `penpot {}`, that is `https://design.penpot.app` if nobody says another one. With the token of a server of your own, that gives it to another one. Read the build file first; if the token went out, a person has to renew it. To work without a server, use `--offline` and the last download.

## Before handing over an app

- [ ] Downloaded from Penpot at that moment, never from saved copies; the hour in the window title.
- [ ] 0 compile errors, 0 crossed boxes, all the places opened at two sizes.
- [ ] Every layer compared with Penpot: box, colour, text, picture. What cannot be compared is listed.
- [ ] Every link clicked, and the ones that go nowhere counted.
- [ ] Every clickable with its hover painted and looked at.
- [ ] The hover of every kind of click measured frame by frame, going in and out: it passes through values between 0 and 1. A picture of the hover does not show that it appeared at once.
- [ ] The transitions looked at frame by frame: no empty instant, no blink of the menu.
- [ ] Looked at by eye, and used as a person does. "It does not crash" is not "it looks right".
- [ ] A list of what is wrong or does not work goes with it.

## Where a change goes

- A check of the design is a file of its own in `internal/rules/`, listed in `PenpotBuiltInRules`.
  What the generator cannot draw stays where it is drawn.
- One file for one thing, about 500 lines at most: `PenpotSourceSizeTest` fails over 600. Split by what
  each part does, never by size alone. What several tests use goes in a `*Fixture.kt`.
- A change that only moves code is proven by generating a real design before and after: no file of
  the code nor of the reports changes. A name that moves to another file can resolve, with no error,
  to another declaration with the same name: the tests found two that the real design did not.

## Lessons

Faults that came out without a warning. Before closing a new one, see if it is one of these again.

| What was seen | Cause | What would have found it |
|---|---|---|
| Some 1,400 clicks of a design went nowhere, and the build was green | A click without link was only a doubt in the report, and nobody read the report | Making every click answer as a fault of the strict build: a doubt that nobody reads is a fault that nobody sees |
| A round piece came out stretched | A copy swapped for one of another size kept the size of the first | Comparing the box of each layer |
| Amounts at the wrong side of their column | The style of a text came without its alignment | Comparing the start and end of each text |
| A disabled button looked active | Opacity set in a copy was left out | Comparing the colour of each layer |
| A picture came out as a dark square | An image used as a mask | Comparing the pixels of each picture |
| The chosen tab was cut | A negative margin was left out | Comparing the box of each layer |
| A huge circle on passing over a bar | The rule for icons was used for a wide layer | Painting every hover |
| The hover glued to the text of a row | The row counted as a layer with its own shape | Painting every hover |
| Two hovers at the same time | A clicked layer inside another one | Painting every hover |
| The hover of − covered the number of its stepper | The painted circle was as big as the area to touch | Painting every hover |
| A click outside a panel did not close it | The box that places the overlay fills the window, so every click was inside | Clicking outside every overlay |
| The X of a panel did nothing | It had no link in the design, and nobody said it | A warning for each close button without a link |
| Everything behind a panel turned black | Each step was a new overlay on top, with its own dark | Going through the steps ten times |
| Screens changed without any motion | It was agreed and planned, and nobody built it | Using the app |
| The hover of a row blinked on crossing to its icon | Two overlapped layers with a hover each, and both faded at the same time | Measuring the hover frame by frame |
| The glow of a photo was not there | The shadow of a picture was left out, and nobody said it | Comparing the pixels around each picture |
| A shadow with a plain colour was accepted | The check of values without a token did not look at shadows | A test with one raw value of every kind |
| A small menu opened as a page, alone in the corner | Its board had no suffix, so it was taken for a screen. No window is that narrow, and nobody said it | Opening every link and looking at what is behind |
| Two contents mixed for an instant on changing a tab | One whole screen faded over the other one | Looking at the change frame by frame |
| The windows of a drawing were missing | A shape without a fill was left out in silence; Penpot paints it with the fill of its group, or black in an imported SVG | Comparing the pixels of each drawing |
| The line of a struck text was thinner | Penpot doesn't use the thickness of the font: it depends on the size of the text | Comparing a sheet with every text style |
| The letters were one unit too low | The line was lower than the font, and Compose and Penpot share out what is missing in a different way | A sheet with every text style |
| A shadow of several layers was left out in the screens | Only the components knew them | A sheet with every shadow |
| A screen with a password stopped the app when its error was shown | The message was measured inside something without a height limit | Each field in its error state, inside a scroll |
| A component was a dashed box in the picture | It was refused, and the build went on without strict mode | A fault fails every build that does not ask for boxes |
| The glow of a photo was of another colour in the comparison | The app takes it from the photo, and Penpot has one colour | Painting the colour of the design in the comparison, and only there |
| A warning said that copies were behind their component, and they were equal | The size of a photo swapped inside the component was compared with its first slot, and not with the layer that the copy follows | Comparing the copy and its main value by value before touching the design |
| The bold words of a text lost their style | No other text used that style, and it was only looked for among the ones in use | A text with bold words, alone in its file |
| A pale line around a filled piece | It was in the picture exported from the design: the mask of its corners ended outside the border | Looking at which of the two pictures is wrong |
| Many pictures disappeared from the report and the rest passed | One refused component took its pictures with it, and only the failures were counted | Comparing the total with the one of the run before |
| A dialog was 0.2 % different, and nothing in it was | Penpot gave a board of 480.004 a picture of 481 rows, left its rounded corners transparent and, without room around, left out the shadow that falls in them | Counting the pixels that differ by area: rows, corners, the rest |
| The boxes of a 6-digit code were 1-2 px off, and the last one ended short of the edge | Penpot rounds each edge of the equal parts of a row; Compose's `weight` rounds each size, and a place arranged afterwards can't change a size | Counting the pixels that change by more than 100, as a sum of the channels: the comparator forgives a border moved 1 px. Parts of equal share go in a layout of their own, by rounded edges; a mend that moves the places only is not enough |
| The chosen day, when it was today, was a circle without its number | A combination of variants that nobody drew, so another one was drawn | A warning of the missing combinations was not enough, as nobody read it: now the call fails and says the ones that there are. Filling them in the code did not work: a row with six properties has more than a thousand |
| The hover of the calendar of a date field was a circle of 20, as its icon | Only the padding of the field counted as room, and a field of a fixed height that centres its layers has none above and below | Measuring the circle of every icon inside a field: 40 in one of 48 |
| Most screens of a file disappeared with a new kind of data, and the build was green | Every page has the same root id, so the layers of the last page took the place of the others | Counting the screens before and after, and a test file with two pages |
| Amounts in copies became strings to translate | The component said that its text was fixed, and the copy only had other words | Generating the same design before and after the change, and comparing every file |
| A right total was painted in red, as an error | The app gave the words of the status, and its color stayed as the design drew it | Using the app with data that is not the one of the design |
| The Close button of a long dialog was out of the window | The whole dialog scrolled, and its layers fixed when scrolling were ignored in silence | A dialog with more data than the one of the design |
| The rounded border of a picture was cut in its corners | The copy was bigger than its main, and its border kept the corners of the main | Comparing the pixels of the corners of each picture that is not of the size of its main |
| A field showed the end of a long text, and the design the start | The cursor started at the end, and a field scrolls to its cursor | Opening each dialog with values longer than their fields |
| An amount lost its first digit, "150" was "50", with a fast person and a slow app | The app gives back what is typed some time later, and the field took that late answer as a change of the app, with all of its text selected again | Typing in a field whose app answers 100 ms later: `PenpotTextFieldFunctionalTest` |
| The buttons with only an icon said nothing to a screen reader | The icon was drawn as a picture without a name, and nobody asked for one | Listing the clickables without words nor a name, as the report does |
| The + of a top bar on a phone said nothing to who can't see it | Its layer is called `action`, in the slot of a bar, and only a note of the report said it | A test of the app that asks every clicked thing of each picture for its words or its name |
| An amount said `+2,345.6…` on a phone | Each text chose by itself how it was cut, and one that got smaller ended with an ellipsis at its least size | One text for all of them, tested with an amount at every width |
| A warning of a cut text went away when another variant of its component got more lines | The most lines of a text were the largest of all the variants, and not the ones of the variant of the copy | Counting the warnings before and after, and asking why there are fewer |
| Two lines asked in a copy inside another copy were one in the app | The names of the inner copies were read from their main, so what the copy itself said was lost | Saying something in a copy of each depth, and looking for it in the code |
| An enum entry `Value6` in the code of an app | A variant value kept the placeholder of Penpot, and it is a valid name, so nobody said it | A warning for each value that is a placeholder |
| The menu of the languages was as wide as the window | Its board had a fixed width without a token, and the boards of the overlays were left out of the rule of the fixed sizes, as the ones of the screens | Opening each overlay over its screen. An exception of a rule names what it is for, and nothing else |
| The hover of a checkbox with its text was as wide as half of its row | A copy that hugs got its width in a board, and not in a slot | The same copy in a board and in a slot |
| A button passed to the slot of a divider was 1 tall | The slot gave the size that its default content already had by itself | Passing something of another size to every slot |
