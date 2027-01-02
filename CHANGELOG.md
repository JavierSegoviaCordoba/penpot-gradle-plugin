# Changelog

## [Unreleased]

### Added

- a warning for a clickable component with neither a background nor space of its own around its content,
  whose hover has a size that the code makes up
- a copy of a screen whose component has a `disabled` variant in Penpot Blueprint is that one while the app
  gives `null` as its click, and the other one if it gives a click, whichever the design draws. Before, one
  drawn as disabled could never be clicked, and one drawn as enabled never looked disabled
- `penpot { inspector { } }` generates `PenpotInspector { App() }`, a floating button over the app that says
  the screen and the component that is clicked, with their links to Penpot and Storybook, and that starts an
  issue of GitHub about them. It is only in the builds with `-Ppenpot.inspector=true`: in the other ones it
  only draws the app
- `shared` of Penpot Blueprint, a component whose data the app gives once, is read, with a warning: the code
  still asks for its data in each screen
- `skips` in a piece of a text of Penpot Blueprint: it is the second one, or a later one, of the same words
- an amount with the code of its currency, as `1.234 EUR`, can't have an ellipsis either
- a `field` of type `choice`, one of a list: nothing is written in it, and a click anywhere on it,
  or Enter, space or the down arrow, open its list
- `effects.hover` of Penpot Blueprint: a picture that a light sweeps over, that comes closer, or both,
  under the pointer. In a component with a `hover` variant, the pointer anywhere over it
- a layer that the `hover` variant draws as an absolute one, or in a board without a layout, goes
  up, down, taller or shorter under the pointer, and takes the same room as before
- a `selected` state of the cells of a code: a written character is chosen with a press or the arrows,
  and replaced by the next one that is typed
- a `hover` variant of a clickable component is the fill of its board under the pointer. Before, it
  was a violation
- the hover of a link with less room at one side takes that same air at the other one, instead of
  being off center
- a fault, a warning in a build that asks for boxes, for a click whose hover a scroll cuts: a layer without a
  background at the edge of a scroll, under or over the fixed layers or in a dialog, without the room
  that its effects need
- `SampleBaseText`, one composable that every generated text is drawn with, and that the texts written by
  hand can use: it takes the most lines, if it ends with an ellipsis and the smallest size that it can
  have, and no letter is lost without a sign of it
- a copy of a component, or a board, of a screen with the proportion lock of Penpot that fills its width
  keeps its ratio, `fillMaxWidth().aspectRatio(800f / 320f)`, as the layers of the components. Before, its
  height was a violation
- the example data of the samples and of `PenpotApp`, with the days and months of their calendars, is
  drawn translated when Penpot Blueprint has a string with its same words in other languages. A fixed text
  without a key takes the translations of the string with its words too
- every text says in Penpot Blueprint what happens when it doesn't fit, with `room`, and one that doesn't
  fails the build, also when it asks for boxes, with the list of them. `wrap` is all the lines that it needs,
  and an amount of money that an ellipsis would cut is a fault. Before, how the text grows in Penpot
  decided it, and nobody was told
- the data of [Penpot Blueprint](https://github.com/JavierSegoviaCordoba/penpot-blueprint) says what a
  design means: texts, clicks, fields, lists, screens and the rest, with its translations as
  `values-<language>`. Data that can't be read is an error with its layer, and what the code can't do is a
  fault, or a warning in a build that asks for boxes. It is the only way: an annotation is free text, and an
  `@` in a name is part of the name
- Penpot Blueprint says the clicks that leave the app or go to a screen that isn't drawn yet, the strings
  that the app chooses, the token of the smallest size of a text and of the time of the change of a field,
  what each key does, the shadow with the color of a picture, the notice of the screens under construction,
  the drawers, and what opens a screen from outside
- a board that Penpot Blueprint says that isn't a screen, as a sheet of icons, is skipped, and a click
  that goes to it is a fault
- a click that Penpot Blueprint leaves undecided goes where its link of the prototype says, instead of
  being a fault
- a clicked layer without words, as an arrow, says what it is to who can't see it: the generated component
  has `contentDescription`, or `minusContentDescription` for a layer inside, and the screens fill it in
  with `accessibleName` of Penpot Blueprint, with the name of the layer, or with
  the screen that its link opens
- the layers fixed when scrolling of a dialog, a sheet or a drawer stay in sight, as its buttons, and only
  the other ones scroll. Before, they were ignored without saying it
- `variants` of Penpot Blueprint: the variant of a component that is the `selected` one, the one that is
  the `disabled` one, and the properties that the app changes in the copies, with `chosenByApp`, which are
  optional parameters of the screen: `stateKind: StatusChipKind? = null` keeps the one of the design. One
  that the component doesn't have is a fault
- `progress` of Penpot Blueprint: the layer that fills its board as the progress goes on, along its `width`
  or its `height`
- `number` in the data of a text of Penpot Blueprint: it is an `Int`, and the first one of a string chooses
  its plural. A string with a plural and no `number` is a fault
- the types `email`, `number`, `amount` and `phone` of a `field`: it has their keyboard, and its value is
  still a `String`
- the `focusedVariant` and the `errorVariant` of a `field` say which variants it has for its focus and its
  error, and its `duration` the time of the change. A `click` that is `null` in a copy says that it isn't
  clicked
- a value of a variant that still has the placeholder of Penpot, as `Value 6`, is a warning of the
  components report, with the component and the property: the code would have `Value6`
- a component that takes combinations of its variants that are not drawn in Penpot says so in the
  report, with how many and a few of them: a call with one of them fails
- what a screen paints by hand, with its own background, border or shadow, is a fault, also when it is
  in one place: it has to be a component. The message says the one of the library that draws the same,
  or the one that lacks a variant with its look, and the screen is still generated
- `PenpotScreensNavigation(screens = { … })`: the screens of the app in the place of the samples of
  their routes, so an app is built screen by screen with the rest of the design around
- the lists of the boards of a screen, as `rows[]`, are parameters with their items and with what
  draws one, as the ones of the components, so an app shows as many as it has. Before, each row of the
  design was fixed in the code. A board whose rows are fixed texts, and isn't a `list`, keeps the rows of the design
- a copy of an image that is `custom`: its picture is data, so it is a slot of its component and a parameter
  of its screen, and the samples show the one of the design
- a closed navigation model: every click says where it goes, with a link of the prototype or with the
  `click` of the layer: a screen, a state of it, out of the app, a screen that isn't drawn yet, or what the
  app does, whose text is the documentation of the callback. The `screen` of a board says if it is opened
  from `outside` and if it is a `state` of another one. A click that says nothing, a target that doesn't
  exist, a state that its screen lacks, a screen that no click opens, a state that lost a link of its screen
  and clicks that contradict each other are faults, so the builds that don't ask for boxes fail with them.
  The exits without return, and the states that no click opens, are only in the report
- `screens { allowsMissing() }` and `-Ppenpot.allowMissing=true`: the clicks to a screen that isn't drawn yet
  are only reported, with each missing screen once and the clicks that ask for it, in `penpotGenerate`
  and `penpotCheck` alike
- the state of a checkbox or a switch of a screen is a parameter, as `rememberChecked` next to
  `onRememberCheckedChange`, with the one of the design in the sample, and its box changes with it.
  Before, the screen drew it always as the design
- the links in the report of the screens have the rows of the lists too: each item of a list with the
  screen that it opens and the widths that link it
- a component without `click` isn't clicked: it has no hover, pointer, focus nor callback, its copies need
  no destination, and a link on one is a fault
- the design lives in Penpot and nothing of it is committed. Ten tasks: `penpotDownload` (the design
  into `build/penpot/design`, only what changed), `penpotGenerate` (the Compose code and the
  resources), `penpotAnalyze` (every fault of the design, in `faults.json`, `index.html` and
  `design.txt`), `penpotCheck` (fails if there are faults; it is part of `check`), `penpotApply`
  (applies the fixes that the faults have, `--only` one of them; the ones that need a decision are
  skipped without it), `penpotUndo` (`--list`, `--id`), `penpotTag` (a version of the design in
  Penpot, all or none), and `penpotGenerateTests`, `penpotSnapshots` and `penpotTest`
- `penpot { version = "…" }`, to build against a tagged version of the design, and the `penpot.cli`
  property, the path to the penpot-cli that `penpotAnalyze` and `penpotApply` run
- `testing { components(); screens(); theme(…) }`: the pictures of Penpot are compared with the
  ones of the generated code, drawn with Compose for the web in Node (limit 0.02 %). Without
  `wasmJs` the plugin adds an isolated `penpotDesign` target, which fails if it is linked to
  `commonMain`
- a board of a screen may be a row of a menu, with `navigation`, and a column that fills the
  rest: the menu stays, as high as the window, and only the column scrolls
- `files("shop") { wide(…); narrow(…) }` in `screens {}`: the Penpot files of an app, whose boards
  are in a directory with its name. A board in the file of the other width is a violation, and so are
  two boards with the same path
- the `click` of a layer or of a component goes to a screen of any page of any Penpot file, as the links of
  the prototype go to the ones of their page, so the screens can be split in several pages and files. A
  screen that no file has, or that several boards have, is a fault of `penpotAnalyze`
- `PenpotScreenBoard` and `PenpotScreenReference`, to compare the screen samples with their boards
- overlays in the screens: `(dialog) [wide]` and `(sheet) [narrow]` boards are one overlay, and
  `(drawer) [narrow]` a drawer, opened and closed by the `open overlay` and `close overlay` links;
  a `(sheet)` without a `(dialog)` is used on narrow screens only, and a `(dialog)` without a
  `(sheet)` on wide screens only, like a drawer
- `FlowRow` and `FlowColumn` for the boards of the screens that wrap their layers
- the minimum and maximum sizes, the corners and the shadows of the layers of the screens
- bars pinned over the screens, as `Scaffold` bars, from the layers with an absolute position
- stacked boards in the screens: a board without a flex layout whose layers overlap is a `Box`,
  each layer placed by its constraints at an edge, at the center or stretched between both edges
- the copies of the screens with other radius tokens than their main pass them as their `shape`
- the `pinned` bar of `systemBar`: a copy of a component that says it, first or last in the content of a
  screen, is as high as the bars pinned over that edge, a `Spacer` of their padding in the app
- the prototype links say the widths of the boards that have them, so a test clicks only those
- the copies of a board with the same name are a violation: they are one parameter of the screen,
  so each one needs a name of its own
- the copies with the same name whose clicks do different things, by their fixed text, their icon
  or their link, are a violation: they would call one callback of the screen, so each one needs a
  name of its own, as `trips head` and `notes head`
- a layer that a copy in a screen hides is optional in its component, and null in the screen
- the items of a list that the caller draws have the values that their component gives them, as
  the color of the links of a footer
- a copy says what only it is, over what its component says, as a `field` of several `lines`: its text
  wraps, while the other copies keep it on one line. How a component is generated, as the variants of its
  focus and its error, can only be said in the component
- the screen that draws a slot does what the copy in it says
- the `enter` of `keyboard`: the action key of a field moves the focus to the `next` layer, or with `submit`
  clicks the button of its board, the only one or the one that says `submit` too
- `startsHere` of `keyboard`: the copy of a screen or an overlay that has the focus when it opens
- `tabSkips` of `keyboard`: a clicked board or a copy inside a main, or the slot of a copy, that the focus
  of the keyboard skips, as the − and + of a stepper
- the `click` of a board inside a main: the component calls a callback of its own on a click on it, as
  `onMinusClick`, like a board with a click interaction in Penpot. One with a selected state, or on a layer
  that isn't a board, is a violation
- `selectAll` of a `field`: it selects all of its text when it gets the focus, with the `selectOnFocus`
  parameter
- the `keys` of `keyboard`: the arrows, Enter, Escape, Tab and Shift+Tab of a field `increment` or
  `decrement` its number between `minValue` and `maxValue`, move the focus to the `next` or `previous`
  layer, `submit` or `dismiss`
- the `click` of a copy of a component that isn't clicked: the screen clicks that copy whole, with a
  callback
- a copy that is `custom` is written by hand
- the `singleLine` parameter of the fields of several `lines`, false by default, and of the ones of type
  `text` or `search`
- a variant property whose values have different texts, slots, images or other properties is a
  sealed interface, with a class for each value that holds only what its variants have, as
  `CalendarDayPurpose.Status(state = CalendarDayState.Variance)`; the screens pass it from the
  values of each copy
- a layer hidden in the main of a component is optional and left out by default, as `subtitle:
  String? = null` or `showBadge: Boolean = false`, and the copies that show it pass it
- the views `month`, `week`, `year` and `months` of `calendar`: calendars of real dates, drawn with
  Calendar by Kizitonwose, which the build adds. Their days are in 7 equal columns under their
  letters, a year has fewer months in a row with less width, and their state scrolls them
- the colors of the months of a calendar: a card with a token of a folder with the 12 months, as
  `color.month.july.frame`, has the ones of the month that it shows, with the `monthColors` parameter
- a pill with the names of the days of the weekend in `weekdays[]`
- the same effects for everything that is clicked, in the components and in the screens: round, of
  48 dp or more, never cut, with a fade, the color of the content and a hand as the pointer. The
  filled buttons rise with a shadow. Their values are the tokens `opacity.hover`, `opacity.focus`,
  `opacity.pressed`, `radius.click`, `space.click.x`, `space.click.y`, `size.click` and
  `shadow.raised`, if the design has them
- the `color.selection` and `color.selection-handle` tokens: the color of the selected text and of
  its handles
- horizontal scroll: a row of one line whose `scroll` is `horizontal` scrolls the layers that don't fit in
  its width, in a component, in a board inside it, in a board of a screen, or in a copy, which scrolls whole
  in its place. A row of a screen whose layers are wider than it in the design, where Penpot clips them,
  scrolls without saying it. The screens draw it with `horizontalScroll(rememberScrollState())`, so a row
  that says it and whose width hugs its layers, one inside another row that scrolls, a column, a row that
  wraps or a layer that fills the width of the row are violations. The screens know if a board shows its
  content out of it (`showContent`)
- the `lines` of `room`: the most lines of a text before its ellipsis, in a component, in a screen, or in a
  text of a copy, which passes it as `titleMaxLines = 2`
- `spins` of `effects`: a layer, a copy, an icon or a whole component that turns forever, as what says that
  something is loading, and stops with the animations of the system
- `room` with `shrink`: a text that gets smaller to fit on its line, down to the size of its `smallest`
  typography token
- a click on the box of a text field gives it the focus
- the variants of a text field with the focus and with
  an error, as its `field` says, aren't parameters. The field draws the first one while it has the focus, and
  the second
  one with its new parameter `error`, the message, with a short animation, and without moving its
  text. The screens have the error of each field
- the `placeholder` of a text field can be hidden in the main, next to its `value`: it is optional,
  and the screens pass the one of each copy, also if the copy shows a value
- `room` with `icon`: a button with an icon hides its text where its row has no room for it beside the other
  layers, as a title. The text is its content description then
- the message of the error of a field grows and fades in and out, instead of appearing at once
- the `variant` of `responsive`: the variants that only are smaller drawings, as Penpot can't scale a copy.
  With them, `MonthYears` has more months in a row in a narrow window, drawn smaller
- the items of the lists of a screen, as the options of a menu, go in the samples where the design
  links them, and the documentation of the screen says it
- a board of a screen, or of an overlay, as high as the window scrolls its layers if they don't fit
  in it, as in a low window or with a large font
- side panels: `(panel) [wide]` and `(panel) [narrow]` boards are one overlay, at the end side of a
  wide window, as high as it, and as big as a narrow one. A `(sheet) [narrow]` board may be the
  narrow one
- when a screen changes to another one, what both have in the same place stays still, and the rest of
  the first one fades out before the rest of the second one fades in, from the side if it is a detail
  of the first one. An app has it with `penpotScreen` and `PenpotScreenMotion`
- a link over several clicked layers, as the one of a bar over its buttons, is a warning that says
  where to put it, and a negative margin says how to do without it
- floating menus: a `(menu)` board opens next to the layer that was clicked, without a dark behind, and
  a board narrower than any window is one too, with a note to rename it. Before, it opened as a screen
- `underConstruction` of `screen`: a screen or an overlay whose board says it draws only its navigation,
  with a notice in the place of the rest, which isn't checked. So an app runs before all of its screens are
  ready. The notice is the component that says `notice`, with a button for each screen that only what isn't
  drawn goes to
- `navigation`: the layers that a screen under construction draws, in a component, in a copy or in a board
  of a screen
- the `title` of `screen`, of a screen or an overlay: what the buttons of the notice that go to it say,
  instead of its name
- the boards under construction are listed in the report, and aren't in the `boards` of the samples,
  so the screenshot tests don't compare them
- `strings {}` in `screens {}`: the fixed texts of the screens are strings of the resources of
  Compose Multiplatform, in the language of the design, and only the data is a parameter. The `text` of a
  layer says which one it is, its key and the data inside it,
  and the report lists the ones that can't be told apart
- the strings of the design are a resource of their own, generated by `penpotGenerate`; the
  translations that are missing or unused are faults of `penpotAnalyze`
- `LocalPenpotLongStrings`, to draw the samples with strings 30 % longer and find what doesn't fit
- the glows `reflection` and `color` of `effects`: the drop shadow of a picture is drawn as the same
  picture blurred, or in its main color, and follows the picture that the app passes
- the drop shadow of a picture is drawn, and its color without a token is a violation, also in a board
  of a component. Before, it was left out without saying it
- a picture and a blurred copy of it, as the glow behind a photo, are one `Painter` parameter, and
  the copy is cropped as the picture
- a layer of a component that goes out of its board by its own padding, as a glow that ends 6 lower
  than its photo, is drawn larger than its board
- the copies of a screen can give the items of a list that is a row other widths than its main, as
  the cells of a table or the tabs of a control that share its width: the component takes the
  modifier of each item, as `cellModifier = { index -> Modifier.weight(1f) }`
- a dotted stroke, the one of Penpot, is drawn as in Penpot, with round dots inside the outline
- a text of a copy of a screen that is drawn on more lines than its `room` has is told by the check:
  the code cuts it
- a dashed box with the name of a component or a layer in the place of the ones with a fault, with
  their links, so one fault costs one box and the rest is generated, in the builds that ask for them
- `penpotAnalyze` says the values without a token of every layer, with the tokens to apply,
  and `--rule Tokens` says only the faults of a rule
- `penpotAnalyze` warns of what the copies change by hand of their components, with how many
  copies change each thing and the values. `components { allowsHandChanges.set(false) }` makes them
  faults
- a copy that puts a layer of its component in another place, with another alignment, margin or
  direction, or that makes it fill, is a fault: the code didn't have it, and nothing said it
- a board that hugs its layers and is under its minimum size is a fault: Penpot ignores that minimum
  and the app doesn't, so they looked different
- the notes of `penpotAnalyze`: what the design has and the code doesn't by decision, as the
  hidden layers, the texts that a copy hides, or a list drawn scrolled
- a screen with a board for only one width is drawn at every width, with a note, instead of a fault
- the copies in the screens change the styles of the layers of their components for other tokens:
  their color, stroke, corners, padding, gap, size and text style are optional parameters
- the styles that a component gives to the items of its list, as the color of the tabs of a bar, are
  the ones of the items that the screen draws
- each icon of a list, as the stars of a rating, has the color that the design gives it
- the icons, the images and the strokes that are straight in a screen, out of any component
- the click of a board of a screen, or of a layer inside a copy, with a link of the prototype
- words of a text or of a field in another style, as a colored one
- the layers of the screens that go out of a padded board by both sides, as a band, the bars pinned
  beside a menu that stays, the strokes of only some sides, and the alignment of one layer
- two layers of a component with one name, in two boards, are told apart by their boards, as
  `texts › title`
- a layer of a copy of a screen that its variant hides is told by the check, with the variant that
  has it: the screen dropped it
- the tasks that download or check a file say its revision, as `Penpot file <id>: revision 42`, to
  know if the committed files are the ones of the design of now

### Changed

- `penpotGenerate` takes less than half the time in a big design: its files are read at the same time, within
  the `--max-workers` of Gradle, and the components are generated once. The code is the same
- `penpotGenerate` only writes the files whose text changed, and deletes the ones that are left over
- `penpotDownload` brings up to 4 files and images at the same time
- `penpotDownload` only brings the fonts again if the design uses a font, or a character, that wasn't there, if
  `penpot-cli` is another version, or if a file changed in a design with fonts that somebody uploaded to
  Penpot. Before, any change brought all of them, which could take minutes
- a call to a component with a combination of variants that isn't drawn in Penpot fails, and says what was
  asked and the combinations that there are. Before, it drew another variant, and only a warning of the
  report said it
- a fixed width without a sizing token in the board of a dialog or of a menu is a violation. Before, it was
  as wide as the window and nobody said it
- the hover of a clickable row with space of its own above and below its content ends at its box
- an optional board whose only words are a text of the app, as the count of a badge, is drawn when there is
  something to say: `showBadge: Boolean = count.isNotEmpty()`, also in a screen. Before, a screen always drew it,
  with a `0`
- each generated `@StoryComponent` says the `id` of its story, and the links of the inspector have that
  same one. Before, the plugin repeated how Storybook makes the ids, and a component without a group in Penpot
  had no link. It needs a `com.javiersc.storybook` whose `StoryComponent` has an `id`
- in a project without `wasmJs`, `testing { theme(name, files) }` says the files of the theme of the tests, as
  `theme("com.example.design.TestTheme", "src/commonMain/kotlin/TestTheme.kt")`, and `penpotTest` fails
  without them. Before, the file was looked for in the text of the code of the project
- the target of the tests of a project without `wasmJs` is one that Kotlin doesn't publish, instead of being
  removed from the metadata after it is written
- nothing is known by its name: a variant called `selected`, `active` or `disabled`, a layer called `fill`
  and a text with digits mean nothing until Penpot Blueprint says it, with `variants`, `progress` and
  `number`
- a `field` of type `number` takes only digits, typed or pasted: `12 a3` leaves `123`. An `amount` takes
  digits and one decimal separator, and a `phone` digits, spaces, `+`, `(`, `)` and `-`. Before, only the
  keyboard of the phone was of numbers, and a letter of another keyboard was written
- the faults of `penpot-cli` say their kind as data, and a value without a token that both find is told once, by
  its layer and its property. Before, it was by the words of the fault and the names of the layers. It needs a
  penpot-cli whose `fixes --json` has `kind`
- the files of a design are read one by one, without what the plugin never uses of them, as the points of the
  drawings, and are left once their components and their screens are extracted. What is extracted goes as data
  from one step to the next, and not as a text that each one reads again. Before, the whole text of all of them
  was in memory at once. A design of 1 GB that needed more than 8 GB is generated with 2 GB, in less time
- the generated code is in the `generatedKotlin` of `commonMain`, so the tools know that nobody wrote it
- `material3 { dark(group = "Mode", theme = "Night") }` says which theme takes the dark colors of Material in
  the slots that the design doesn't have, and `withoutDark()` that there is none. A design with several themes
  that lacks some slot fails without it. Before, it was the theme with `dark` in its name
- the weekend of a calendar is the one of the region of the user, as Friday and Saturday in Saudi Arabia, and
  the app can give another one in `weekend`. Before, it was always Saturday and Sunday
- `testing { tokens() }` paints every color alone. Before, one named `on-…` was a text over another color
- two components with the same name take the one of their group both, also in a group named `native`
- the blocks `material3 { }` and `testing { }` are the classes `PenpotMaterial3` and `PenpotTesting`, and not
  classes inside `PenpotExtension`
- the answers of `penpot-cli` are read whole, with the format 1 of its `--json`: a field that isn't there, a
  kind that isn't known or another format fail with their name, and before writing anything in Penpot. It
  needs a `penpot-cli` with that format
- a fault with several fixes shows them, in `penpotCheck` and in its page, and `penpotApply --only=icon-size:2`
  writes the one that is chosen. Before, it was a fault to fix by hand
- `penpotAnalyze` fails if `penpot-cli` couldn't look at a file, and `penpotSnapshots` if a picture isn't
  whole. Before, there were no faults there, and the tests compared with half a picture
- a fault of the design fails every build, and not only the ones whose task has a name of a release: the
  final web of `wasmJsBrowserDistribution` could have a box in the place of a piece. `-Ppenpot.boxes=true`,
  or `strict(false)`, asks for the boxes
- `penpotTest` takes as equal what is up to half a pixel from its place, and not a whole one: a screen
  moved a pixel, or a border of 1 drawn with 2, was 0 % different
- the samples of each screen are in a file of its own, as `OrdersScreenSample.kt`, with their
  actions in `PenpotScreensActions`, so a design with hundreds of screens compiles
- the design is committed in a file for each component and for each board, as
  `components/inputs/button.json` and `screens/orders/detail.wide.json`, instead of
  `components.json` and `screens.json`. The copies only have what they change of their components,
  the photos are images, and the boards under construction are whole. `components.file` and
  `screens.file` are now `directory`. Run `penpotGenerate`, and
  delete the old files. The generated code is the same
- all the problems of the tokens, and all the ones of a component or a screen, are told at once,
  instead of only the first ones
- the report of the screens tells the copies that don't have the last changes of their component,
  or that have another size than it
- every folder of tokens is a group of the theme, as `SampleTheme.color.month.april.frame` instead
  of `SampleTheme.color.monthAprilFrame`. The tokens directly in `color`, `space` and the other
  first folders keep their names, and so does what `MaterialTheme` gives. A theme with more colors
  than a class can have, which crashed when it was loaded, works with folders, and fails when it is
  generated without them
- only the buttons whose fill stands out of `color.surface` rise on a hover: the chips with a soft
  color show the color of a hover, as the ones without a background
- a press grows with a soft edge, which a wide row doesn't cut in straight lines
- the space over and under the content of a screen scrolls with it, so it doesn't cut the effects
  nor the shadows at its ends
- a text of one line ends with an ellipsis where it doesn't fit, instead of being cut: it has
  `overflow = TextOverflow.Ellipsis` instead of `softWrap = false`. So does the placeholder of a
  text field that is one line in the design
- a row of one line whose layers don't fit has one that gives way, with `weight(1f, fill = false)`:
  the first one that isn't a value, as an amount or a count, which stay whole. The components file
  says the texts that are values, so run `penpotGenerate`
- a board with texts whose height is a sizing token has it as its minimum height, and grows with
  its texts. One with a picture, or a copy smaller than its main where its texts fit with the
  largest font, keeps its size

- a copy in a screen that keeps a fixed size of its main without a sizing token, where its
  component leaves that size to the layout it is in, is a violation, as the copies in the
  components already were: the screen dropped that size. A component written by hand leaves both
  of its sizes to its copies
- a copy of an official component of Material 3, with `native`, may keep the fixed size
  of its main without a sizing token: its size is Material's

### Deprecated

### Removed

- the layers called `hotspot`: the click is of the layer that is clicked, which Penpot Blueprint says
- the lines with `@`, as `title @lines: 2`, in the names of the layers and in the annotations, and the names of
  `customMarks` of `components {}`. Penpot Blueprint says all of it, and `custom` needs no declaration. Nothing
  looks for them any more: one that is left is part of the name
- the tasks `updatePenpotComponents`, `updatePenpotScreens`, `updatePenpotStrings`,
  `checkPenpotStrings`, `validatePenpotDesign`, `previewPenpotFixes`, `fixPenpotDesign` and
  `undoPenpotFix`, the committed files of the design (`tokensFile`, the directories of components and
  screens, `strings.changesFile`), the `--flow` and `--rule` options, the JSON report, `linuxImage`
  and the Roborazzi tests

### Fixed

- a copy in a slot that hugs its layers, as a checkbox with its text, no longer takes all the width of its
  row
- a row component that hugs its layers is as wide as them when its text fills it, and not as its parent
- the icon that shows and hides a password had no name for who can't see it: `accessibleName` is taken in it, and
  else its name is the one of its layer
- a component whose `systemBar` says that the system draws it is not generated nor checked: what it draws,
  as the clock of a phone, asked for tokens. The report names them
- the helpers that only a layer in the box of a fault would call, as `penpotScreenSideBorder`,
  `PenpotScreenMinimumGap`, `PenpotScreenBars` or the one of a copy that turns, are not written
- a `field` of type `code` that says `focusedVariant`, `error`, `selectAll` or `keys` is told that its cells
  have its states and its keys, with only what it says. Before, it was told that it had no `field`, and one
  with a `hover` variant was asked to remove what it didn't have
- the report of the screens says the name of a list of a board in the links of its items, as "the item
  `Blue notebook` of `orders` → `Order`". Before, it was empty
- a copy with the color or the corners of another variant of its component keeps them. Before, they were lost,
  and the report said that the code had them
- a font of the project that can't be read, or whose height isn't known, is a warning with its file and the
  reason. Before, its texts rested at another height and nothing said it
- a key of a string can start with a number, as `404.title`
- the history that `penpotUndo` reads is written all at once, so a cut doesn't lose it
- the tasks that wait for `penpot-cli`, Node or Penpot end after an hour, which their `timeout` changes,
  and say what they are doing meanwhile. Before, one that hung never ended and said nothing
- a download that is cut halfway is an error after a minute without a byte. Before, it never ended
- `penpotApply` reads the `--json` answer of `penpot-cli`, and not a sentence for people: with another
  wording, the fixes were written and couldn't be undone
- `penpotGenerateTests` says that a design has no token `breakpoint.wide`, instead of only that its components
  have no sample
- the pictures of Penpot have a theme of every group on. Before, with two groups in `testing { themes(…) }`, as
  `Mode` and `Brand`, each picture only had one of them
- the list of a field to choose from opens next to the field, with its place and its width, and not next
  to the button that was clicked before
- the lines of a text that a copy inside another copy says, as a cell of a row, are the ones of the app, and
  a copy that needs more lines than the ones of its own variant is told. Before, both were lost in silence
- a text with `shrink` that doesn't fit at its smallest size, as an amount in a narrow window, takes another
  line. Before, it ended with an ellipsis and lost its last digits
- a field lost the first digit typed after a click or after Ctrl+A when the app gives back the text some
  time later, as from the background: the field took the late answer as a change of the app
- the lines that Penpot Blueprint gives to a text of a copy inside another one, as the text of a cell of a
  table, were asked to the outer copy, which has no such text, so its component wasn't generated
- the message of a field that is drawn with an error is only its `error`: before, the same text was
  its `supporting` too, so the field said it also when it was right
- a text longer than its field shows its start when the field has no focus, as in the browser, and not
  its end
- the border of an image of another size than its main goes round the corners of the copy. Before, it
  was the one of the drawing, scaled with it, and the corners cut it
- the layers that share a row in equal parts (three or more, as the boxes of a code) have the edges of Penpot:
  each edge is rounded to a pixel on its own, in a row of the file, and not each size, with which the last box
  ended some pixels before the edge. A list whose items take their width from the code that calls it keeps a
  `Row`
- the overlay boards named `(sheet)` and `(dialog)` are found by the tests of the screens
- a state that hides a layer isn't asked for the link that the layer has in its screen

- the opacity or the blur that a copy gives by hand to an icon, a photo or a slot of its component is
  in the code, or a violation without a token, and wasn't in it nor told
- a picture used as a mask, as the one of a code, with several sizes in its component or in a screen
  was a filled square
- a copy swapped for another component, or for another variant, had the size of the one before it
- the text style that a copy changes, or that a component gives to the items of its list, has the
  alignment of the design, and was aligned to the start
- a cell of a row swapped for another variant had the styles of the first one passed over its own
- the text of a link was the one of a hidden layer
- a list whose items a variant hugs and another fills wasn't generated when a copy gives them other
  widths: the parameter of their modifier is null by default, and each variant draws its own widths
- a copy whose component doesn't have one of its hidden layers any more, or has it made again, is
  drawn besides its violation, and not a box
- a bar pinned away from its edge, or a bar inset in the middle of the content, doesn't box the whole
  screen: only the bar is a box, at its edge, and the content has the height of the bars as padding
- one month alone, as in a dialog, with a copy of the smaller variant of its calendar was drawn with
  the letters and the days of the full one, so its weekdays didn't fit
- a row that scrolls aligned to its end, in a screen or in a copy, started at its first layers and
  not at the last ones that the design shows
- a screen under construction whose navigation doesn't go back, as a dialog without a button to
  close it, has a button in its notice that does, with the text of the layer that goes back in the
  design
- a calendar in a board as high as the window crashed its screen: the content of a board has a height
  only for the layers that fill what the others leave, and a calendar beside one of them is a
  violation
- an icon or an image that can't be drawn is a crossed box in the theme, besides a fault, so the
  screens that read it compile
- the name of an icon or an image can start with a number, as `icon._24h`, and the names of the
  design can have the letters of any language, as `botón`
- the screens find the icons and the images in the groups of `iconsGroup` and `imagesGroup`, and not
  only in `Icons` and `Images`
- the copies of a component with `native` can change the styles of its layers, which are
  parameters: the official component takes the ones of its texts, and the documentation of the others
  says that they aren't used in its theme
- a copy that gives another color or width to a dashed or dotted stroke passes it as the `border` of
  its component, which keeps the dashes of its design; another style than the one of the component is
  a fault
- a copy that changes the border of the box of a field passes it, and the field keeps the borders of
  its focus and its error
- the width that a layer of a copy fills isn't a size without a token when its height is another one
- a slot whose copy changes the style of a text imports `TextStyle`
- a slot that takes a text style, a shape or a stroke that a copy changes didn't import its type, so
  the component didn't compile
- a row of a screen that hugs its layers, with one that fills its height, took all the height that
  the screen had left: it is as high as its highest layer
- a board whose height token is its minimum height too cut the texts that didn't fit in it
- the text of a layer with the name of another one, in the board of its board, was the one of that
  other one
- a copy with another variant than the one of its place in the main is compared with its own
  variant, and a color or a shadow by its token, not by the value of the theme that the file shows:
  neither one is told as a copy without the last changes of its component
- a copy of a component written by hand, in a slot of another copy of a screen, is a parameter of
  the screen, instead of a violation
- a link on a layer of a copy with a click of its own, as `back`, is where its
  callback goes, `onBackClick`, also if only a variant has it, instead of a link that goes nowhere
- a text decoration that the typography token of the text has, as `line-through`, isn't a
  violation; a text without the one of its token is
- a link to an overlay whose boards have no suffix says the names that they need
- a copy hidden in the main of a component is optional, instead of a violation that says that it
  overrides its visibility
- a layer hidden in some variants of a component, which others draw, isn't a violation nor an
  optional parameter: only the variants that draw it have it
- the photo of a component that its copies resize to cover a board that doesn't clip it, as the one
  of a shadow, is cropped to it instead of a violation. The components and the screens files say it,
  so run `penpotGenerate`
- a board that stretches its layers is no longer a violation if all of them already fill it
- the texts of the items of a list that are strings have the key of their text: they had the same
  one, which was a violation
- a text field was higher empty than with a text, so what is under it moved with the first letter
- the cursor of a text field that gets the focus from the code, or whose caller changes its text,
  was at the start: it is at the end
- a field that is alone in its box, as the number of a stepper, was at the left of its box, half
  cut: it is where the box has it, also while it is edited, and the box grows with it
- a click on a field with `selectAll` placed the cursor: the first one selects all of its text
- a text of auto width in a main that a copy draws on several lines, in a screen or in another
  main, as the label of a checkbox in a narrow screen, was cut to one line: it wraps, or it is a
  violation if it can't, as in a row with a layer that fills it. The components and the screens files
  say the `lines` of the texts that have several ones, so run `penpotGenerate`
- a text of auto width with line breaks is no longer cut to its first line
- a board of a screen with a gap scrolls, with its gap between the layers that scroll
- the screens draw the layers of a copy inside a copy that the component draws as its own
- a list inside the items of another list no longer adds an unused type parameter to the screen
- the items of a list that a copy in a screen hides are no longer drawn
- the text of a field that a copy in a screen hides is empty
- a board of a screen that wraps breaks its lines by the minimum sizes of the layers that fill it,
  as Penpot does, not by their content
- a dashed stroke no longer crashes a layer smaller than it, as one measured at zero
- a board of a screen that wraps its layers and hugs them draws all of its lines, as Penpot, even
  past the end of a board of a fixed height, instead of none of the ones that pass it
- the text of a field whose value is only spaces is empty, so it draws its placeholder
- a board of a screen that spreads its layers, as with `space-between`, keeps its gap as the minimum
  space between them, as the components do: a text that fills the row touched the layer before it
- a copy of a screen that hugs its width, of a component with a layer that fills it, is as wide as
  its layers: it took the whole line, and the layer after it was in the next one
- the texts of the screens keep their alignment, as a centered title
- the samples of a screen draw the items of a list as the board of each width has them, as a row with
  its button at the end in the wide one: they had the ones of the narrow board
- a component whose code passes the 64 KB that a method of the JVM can have, as one with many
  variants and layers, didn't compile: its variants with the same layers share their code, and the
  other ones are in functions of their own
- two files with a layer that spins declared the same class, so the package didn't compile
- a layer that goes out of its component by both sides, as a band under a row, is as wide as it is
- a slot whose color only some variants of the component change has it, and the one of its own
  component in the others; so has an optional slot
- the hover of an icon in the middle of a higher box, as the calendar of a date field, was a circle as small
  as the icon: only the padding of the box counted as room, and not what its height leaves
- a layer of a copy swapped in the main of another component, as the icon of a `nav-row` in a
  `side-nav`, has the name of its slot in the screens, so the screen passes its icon

### Updated
