# Penpot Gradle Plugin

Generate a Compose Multiplatform theme, and optionally a composable per component, from the design
tokens and the components of a [Penpot](https://penpot.app) file.

### Apply the plugin

```kotlin
// build.gradle.kts
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("com.javiersc.penpot") version "$version"
}
```

The generated code is added to `commonMain`, with the Compose libraries it uses.

### Usage

```kotlin
penpot {
    fileId("00000000-0000-0000-0000-000000000000")
    packageName("com.example.design")
    name("Sample") // generates `SampleTheme`
    material3() // the theme also provides `MaterialTheme`
    components {
        material3(themeGroup = "Style", theme = "Material")
        customMarks("heatmap")
        strict()
    }
}
```

Penpot has the design, and nothing of it is committed. Penpot needs an access token in the
`PENPOT_ACCESS_TOKEN` environment variable or Gradle property (Penpot → Your account → Access
tokens).

### Tasks

Each task reads what the one before it writes, so Gradle runs them in order and skips what hasn't
changed. Only `penpotDownload` talks to Penpot to read it.

| Task | What it does |
|---|---|
| `penpotDownload` | Downloads the design into `build/penpot/design`, only the files that changed. |
| `penpotGenerate` | Generates the theme, the components and the screens before Kotlin compiles. |
| `penpotCheck` | In `check`. Fails if the design has faults, and says how to fix each one. |
| `penpotApply` | Writes in Penpot the fixes that have only one right answer. |
| `penpotUndo` | Takes back what `penpotApply` wrote. |
| `penpotTag` | Saves a version of the design in Penpot, named as the version of the project. |

With `testing {}` there are three more: `penpotGenerateTests`, `penpotSnapshots` and `penpotTest`
(see [Tests of the design](#tests-of-the-design)). `penpotAnalyze` finds the faults for
`penpotCheck` and `penpotApply`, and it isn't in the list of tasks.

```
$ ./gradlew penpotGenerate
Penpot file `Sample Library`: revision 412
```

- **`penpotDownload`** asks Penpot if each file has changed, which takes a moment, and only
  downloads the ones that did. The same build is up to date the second time, so `penpotGenerate`
  doesn't run again. Without a connection, or without a token, the design is the last one that was
  downloaded, with a warning. `--offline` does the same. If there is none, the build fails and says
  so. In the sync of Android Studio, it only runs `penpotGenerate` and the task before it, and a
  sync without a design ends with a warning.
- **`penpotCheck`** fails with every fault, the first 50 at once, and the path of a page that shows
  them all, with a picture before and after each fix. Where the design is not finished (see
  [Screens under construction](#screens-under-construction)) it only warns.

  ```
  The Penpot design has 2 faults: file:///…/build/penpot/analysis/index.html
    - button-primary-color: Library > Button / Primary > label: its color has no token → Apply the token `color.ink`, with `./gradlew penpotApply`
    - card-radius: Library > Card: its radius is 12 and two tokens have it → you decide: Apply the token `radius.md`, with `./gradlew penpotApply --only=card-radius`
  ```
- **`penpotApply`** writes all the fixes that have one right answer, or none: if somebody changes the
  design while it runs, or one fix goes wrong, it writes nothing. It never writes a fix that only
  exists because a value matches a token: a person decides it, and says its name,
  `--only=card-radius`. `--only=a,b` writes only those. It needs [`penpot-cli`](#penpot-cli), and it
  refuses a fixed version of the design.
- **`penpotUndo`** goes back one `penpotApply` at a time, the last one first. `--id=2` takes back
  that one, `--list` shows what `penpotApply` wrote and takes back nothing. It only takes back what
  `penpotApply` wrote, and nothing if somebody changed the same layers after it. The history is in
  `.gradle/penpot/fixes.txt`.
- **`penpotTag`** saves a version in each Penpot file of the design, named as `version` of the
  project, `1.4.0`, in all of them or in none. It refuses a name that a file already has. It never
  runs with `build`, so run it at a release: `./gradlew penpotTag`.

### Version of the design

By default the design is the one that Penpot has now. To build with another one, name it with
`version`, or the `penpot.version` Gradle property, which also works with `-Ppenpot.version=1.4.0`:

```kotlin
penpot { version("1.4.0") } // what `penpotTag` saved at that release
```

All the files of the design come from that version and are downloaded once. A fixed version can't be
fixed, so `penpotApply` refuses it.

### penpot-cli

`penpot-cli` paints the pictures of Penpot, finds the faults that can be fixed and writes the fixes.
The plugin needs it for `penpotApply`, `penpotUndo`, `penpotSnapshots` and for the fixes of
`penpotCheck`. It has no release yet, so give the path of its `cli/main.mjs` in
`gradle.properties`, or with `-Ppenpot.cli=…`:

```properties
penpot.cli=/path/to/penpot-cli/cli/main.mjs
```

Without it, `penpotCheck` still checks the rules of the generator, and says that the fixes aren't
found.

### The design

The tasks read the files of the design from `build/penpot/design`: a JSON for each Penpot file, as
Penpot gives it, `files.json` with the list, and their images:

```
build/penpot/design
├── files.json
├── 00000000-0000-0000-0000-000000000000.json
└── images
    └── 7f0c…
```

- **Names.** The parts of the name of a screen are separated by `·`, `/`, `›`, `>`, `|` or `-`, with a
  space at each side, as `Orders · Detail [wide]`. The first part is its flow. Two boards with the
  same name and width are a fault.
- **Apps.** `files("shop") { … }` gives a name to the Penpot files of an app, with the ones of each
  width, so a board in the file of the other one is a fault:

  ```kotlin
  screens {
      files("shop") {
          wide("00000000-0000-0000-0000-000000000001")
          narrow("00000000-0000-0000-0000-000000000002")
      }
  }
  ```

  The composables of all the apps are in the same package, so their screens can't have the same name.
- **A library that someone is editing.** Penpot gives a file as it is at that moment, with what isn't
  published yet. So a build while someone edits the library mixes its new components with screens
  that still have the published ones, and the check says that many copies lack its last changes.
  Build when the library is published and the screens have accepted it, or use a fixed version.

### Check of the design

`penpotCheck` checks the design with every rule of the generation, and says all the faults at once.
It reads the boards under construction whole, so what they lack is known before their mark leaves.

- `build/reports/penpot/generate/components.txt` and `screens.txt` have what each generation found,
  and `build/penpot/analysis/design.txt` each fault of the rules, by app, flow, board and layer.
- **Missing combinations.** Each variant property is a parameter, so a call can ask for a
  combination that no variant draws, as a day that is selected and today. A warning says how many
  there are and names a few: draw the ones that an app needs.
- **Copies compared.** A copy has to have the style of the variant that it is, also where another
  variant is in the main around it. A color is compared by its token, so a file that shows another
  theme than the library isn't a fault. A style that differs is one: the copy doesn't have the last
  changes of the library, or somebody changed it by hand.
- **Values without a token.** Each one says which token to apply: `` `row`: its height is 46 without
  a token: apply a sizing token to it: none is 46, and the closest are `size.row` (48) and
  `size.control` (44) ``. In a copy whose component has one, it says that token.
- **Changes by hand.** The component is the source of the design, so what its copies change of it, as
  a color or a padding, should be in it. The code has what they change, and a warning says how many
  copies change each thing, the most usual first, with the values:

  ```
  Warnings: the copies change by hand what their component has
    37 copies of `Cards / order` change the color by hand: put it in the component, or make a variant
  ```

  Where a copy puts a layer of its component, as another alignment, a margin or a layer that now
  fills, isn't in the code, so it is a fault. When a design has no changes by hand left, this makes
  the new ones faults too:

  ```kotlin
  penpot { components { allowsHandChanges.set(false) } }
  ```
- **Minimums that Penpot ignores.** Penpot doesn't apply the minimum height of a board that hugs its
  layers, and the app does. A row drawn 58 high with a minimum of 64 is a fault: fix its height with
  the token of the minimum too. The app still makes it higher if its texts don't fit.
- **Notes.** What the design has and the code doesn't by decision, as hidden layers, a list drawn
  scrolled, or a screen with a board for only one width, which the app draws at every width.
- **Consequences.** What only fails because a component has faults, as its copies in the screens, is
  told apart, under that component.
- **Boards ignored.** The boards whose name has no `[wide]` nor `[narrow]` aren't screens. They are
  listed, so none is forgotten.
- **To confirm.** What isn't a fault but may be one: the texts that look like data, and the clicks
  without a link in the prototype.
- **Translations.** With `strings {}`, a translation that would be drawn wrong is a fault, and one
  that lacks a string or has one that no screen has is a warning, or a fault with `strict()` (see
  [Translations](#translations)).

A fault doesn't stop the work of the rest of the team. The code has a dashed box with the name of the
layer or the component in the place of each one that can't be drawn, with its links, and everything
else is as in the design. With `strict()`, in `components {}` and in `screens {}`, the build fails
instead, and a build that makes a release, as `assembleRelease` or `publish`, always does.

**What a screen paints is a component.** A board, a rectangle or a line of a screen with its own
background, border or shadow is a fault, also when it is in one place, as nobody can tell later that
two pieces drawn by hand were the same one once one of them has changed. The board of the screen
paints its background, the boards inside only place what they have, and texts and photos are content.
The message says the component of the library that draws the same, or the one that has the same
content and lacks the look, which needs a variant. The code of the screen is still generated:

```
Orders [wide]: `today` is drawn by hand in the screen, with its own background: the component
`Lists / card` draws the same, so place a copy of it
```

It finds what breaks a rule: values without a token, fixed sizes, layers out of a layout, copies
that change the style of their component or that lack its last changes, wrong marks, screens without
one of their widths, links to no screen or to another one in each width, texts that are neither
fixed nor data, layers whose names can't be told apart, and what a screen draws by hand. It can't know if a design is right: a
token or a variant that is valid but another one, a wrong text or picture, two layers that overlap
where that is allowed, the order of the layers, or if it looks good. That needs somebody to look at it.

### Token folders

Every folder of tokens in Penpot is a group of the generated theme, at any depth, so a token is
read by its name in Penpot:

| Token in Penpot | In the app |
|---|---|
| `color.surface` | `SampleTheme.color.surface` |
| `color.map.ink-700` | `SampleTheme.color.map.ink700` |
| `color.month.april.frame` | `SampleTheme.color.month.april.frame` |
| `size.chat.thread.md` | `SampleTheme.size.chat.thread.md` |

- Each folder has a class, named after its path, as `SampleColorMap`. When all the folders inside
  one have the same tokens with the same types, as the 12 months of `color.month`, they share one,
  `SampleColorMonthItem`, so a function takes the colors of any month:

  ```kotlin
  @Composable
  fun MonthCard(colors: SampleColorMonthItem) { … }

  MonthCard(colors = SampleTheme.color.month.april)
  ```

- A token and a folder with the same Kotlin name, as `color.week-day` and `color.weekDay.today`,
  are a failure: one of them needs another name.
- A constructor of the JVM has 255 slots and a color takes two, so a folder with more than 126
  colors is a failure that says so. Group some of them in a folder.

### Selected text

With a token `color.selection`, the theme gives it to the background of the selected text of
everything inside, instead of the color that Compose has by default. It is drawn under the text,
so it needs some transparency, as `#F8CE4773`. `color.selection-handle` is the color of the handles
of a touch screen, or the same one, opaque, without it.

### Clicks

Everything that is clicked, in the components and in the screens, has the same effects, in
`SampleClickEffects.kt`:

- **What it is.** A layer with a shape keeps it. One that is only an icon has a circle of 48 dp, or
  more, around it. A text or a row without a background has rounded corners and some air around it.
  They take no place, so the layout is the one of the design, and nothing cuts them. Two neighbors
  share the space between them.
- **Color.** The one of the content of the layer, 12 % for a hover and for the focus, and 20 % for a
  press, or stronger if it wouldn't be seen. The texts keep a contrast of 4.5:1.
- **Filled buttons.** They keep their color and rise with a shadow, and go down with a press. They
  are the ones marked as `@clickable: button` whose variants all have an opaque fill, no stroke and
  no selected state, if that fill stands out of `color.surface` in every theme, with a contrast of
  1.3 or more. The ones that are almost as the surface, as the chips with a soft color, show the
  color of a hover as the other layers.
- **Press.** It grows from the pointer to all of the layer with a soft edge, so a wide row doesn't
  cut it in straight lines.
- **Inside a board.** In a board with a background or a border, as a card or the pill of a stepper,
  the effects of a layer without a background keep a gap to its edges and follow its corners. A
  circle gets smaller to fit there, or beside a number, and the area to touch is the same.
- **One at a time.** In a clicked layer inside another one, only the inner one shows them.
- **Motion.** They fade in 120 ms and out in 200 ms, in `SampleClickMotion`, wherever the click
  comes from. No mark is needed.
- The pointer is a hand. A disabled layer has neither the hand nor the effects.

Their values are tokens of the design, if it has them:

| Token | Without it |
|---|---|
| `opacity.hover`, `opacity.focus` and `opacity.pressed` | 0.12, 0.12 and 0.2 |
| `radius.click`, the corners of what has none | 12 |
| `space.click.x` and `space.click.y`, the air around a text or a row | 12 and 8 |
| `space.click.gap`, from the effects to the edges of the board where they are | 4 |
| `size.click`, the smallest circle and area | 48 |
| `shadow.raised`, the shadow of a filled button, which can be another one in the dark theme | `0 4 12`, 20 % of black |
| `color.surface`, what is under a layer without a background | The color of the content isn't corrected |

### Names for screen readers

A clicked layer without words, as an arrow or the bell of a header, says what it is to who can't see it.
The generated component has a parameter for it: `contentDescription` if it is clicked whole, or one named
after the layer, as `minusContentDescription`. It isn't there if the layer has words, and a number isn't
words.

The screens fill it in, with a string to translate. It is, in this order:

1. what the copy says, in Penpot Blueprint or with `@accessible-name: Previous day`,
2. what its component says,
3. the name of the layer: `previous-day` is `Previous day`,
4. where its link goes: `New order` if it opens `Orders · New order (dialog)`, or `Back` and `Close`.

A name that says nothing, as `action`, `icon-button` or the name of its component, isn't used. If nothing
says it, the layer is in the report of `penpotCheck`, with what to do.

### Text fields

A field, of a component marked as `@text-field`, behaves as the ones of the system:

- Its box, the nearest board around its text with a background, a border or corners, is the field
  too: a click on its padding, or on an icon in it that isn't clicked, gives it the focus.
- The cursor is at the end when the focus comes without a click on its text, as from the code, from
  the keyboard or from its box, and it stays there while its caller changes the text, as a date
  with its separators. With `@select-on-focus`, all of its text is selected instead.
- Without the focus, a text longer than its field shows its start.
- No key is lost when its caller gives back what is typed later, as from the background: what it still
  shows of before the last key is not a change of its own. What the caller doesn't take, as a letter in
  a number, goes after half a second.
- It is as high empty as with a text: the height of a line of its typography token.

Its example, the text `placeholder`, is drawn while the field is empty. Next to a visible `value`, as
two layers in the same place, hide it in the main: then it is `placeholder: String? = null`, and only
the copies with an example have one. In a screen, a copy that shows `value` and hides `placeholder`
still passes its text, so the field draws it once it is cleared. Only spaces, as in the main, are no
example:

```
email (copy)
├── value         john.doe@example.com
└── placeholder   Write your email          (hidden)
```

```kotlin
Field(value = email, onValueChange = { email = it }, placeholder = "Write your email")
```

Its focus and its error are drawn as variants, and their marks say that no caller chooses them:

```
@text-field
@focused: motion.fast
@error: supporting
```

- **Focus.** `@focused` is the mark of the variant `focused`, as `state=focused`: the field draws it
  while it has the focus. It changes in the milliseconds of the number token of the mark, or in the
  ones of the clicks, 120, without a token. If the variant has another name, the mark says both:
  `@focused: state = typing | motion.fast`.
- **Error.** `@error: supporting` is the mark of the variant `error`, and `supporting` is its text
  with the message. The field has a parameter for it, which a screen reader says too. The message is
  in the place of the text, or under the field if the other variants hide it. It grows and fades in and
  out in the time of the focus, so what is under the field moves with it, and at once if the system
  has no animations. An error is drawn over
  the focus. When to check a text, and when to forget its error, is of the app:

  ```kotlin
  Field(
      value = email,
      onValueChange = { email = it; emailError = null },
      error = emailError, // "Write an email, as john.doe@example.com", or null without an error
  )
  ```

- **What they change.** Only the colors, the borders, inside of their layer, and the message, over
  the variant `default` of the same property, so nothing moves while a field is edited, also with a
  wider border. Anything else, as a padding or a height, is a violation.
- **A password** whose field is a copy of another one has the same variants, with the copy in that
  state. What it draws over the copy, as the eye, stays on the box of the field when the message is
  under it, so the variant with the error can give the layer over the copy another height or padding.
- The screens have an error for each field, as `emailError: String?`, and the samples have the ones
  that the design draws.

### Buttons in a narrow row

A button beside a title can be only its icon where its text doesn't fit, so the title is never cut.
The mark is in the name of the copy, or in the annotation of the main for all of its copies:

```
header (row)
├── title
└── actions (row)
    └── new booking @collapse: label      icon "+", label "New"
```

- The row is measured when it is drawn, so there is no width to choose: if its layers, in one line and
  with their texts whole, are wider than it, as in a narrow window or with a large font, the text of
  the button and the gap next to its icon take no space. The row is the outer one of the rows that
  the button is in, up to a column.
- The button keeps its height and its padding, and the hidden text is its content description.
- `<text>` is a text of the component next to an icon, in a row. A copy that hides the icon keeps its
  text.
- The other layers don't change: a title that doesn't fit beside the icon either wraps, gets smaller
  with `@shrink` or has an ellipsis, as its component says.

### Variants

Each variant property of a component is an enum, as `tone: ChipTone`, when all its values have the
same texts, slots, images, clicks and other properties. When its values have different ones, the
property is a sealed interface, with a class for each value that holds only what its variants
have:

```kotlin
// purpose=events: a dot and selected=yes|no; purpose=status: state=balanced|variance
public sealed interface CalendarDayPurpose {
    public data class Events(
        public val selected: CalendarDaySelected,
        public val dot: String,
    ) : CalendarDayPurpose

    public data class Status(public val state: CalendarDayState) : CalendarDayPurpose

    public data object Holiday : CalendarDayPurpose
}

CalendarDay(purpose = CalendarDayPurpose.Status(CalendarDayState.Variance), day = "18")
```

- What every value has stays a parameter of the composable, as `day`.
- A property that only changes inside some values, as `state` in `purpose=status`, is an enum in
  their classes.
- A value without anything of its own is a `data object`.
- A component has one sealed property: the one with fewer values, and first the one whose values
  have every combination of what changes in them.
- The lists, `enabled`, the styles of the root, the photo of `@shadow-from-image` and the slots
  marked with `()` stay parameters of the composable, as their code reads them in every variant.
- The components marked with `@material` and the cells of a code keep enums.
- The screens pass the class of the value of each copy, with its texts and properties.

### Pictures and their glow

A copy of an image is a `Painter` parameter named as its layer. Its glow is one drop shadow in the
layer of the picture, and a mark in the name of that layer that says what the glow is made of:

- `photo @glow: reflection`: the same picture, blurred behind it.
- `photo @glow: color`: one color, the main one of the picture.

```kotlin
Thumb(photo = painterResource(Res.drawable.lisbon)) // draws it, and its glow behind
```

- The offset, the blur, the spread and the opacity are the ones of the shadow. Its color isn't used,
  so it needs no token: give it a color of the sample picture, to see in Penpot which shadows come
  from a picture.
- The glow follows the picture that the app passes, also one that is loaded later.
- It has the corner radius of the layer of the picture. The board around it must not clip it.
- In the main of a drawing, as an image with a drop shadow of its own, the shadow is only drawn by the
  copies that have the mark. A copy without the mark that a board cuts whole draws nothing, and one
  whose shadow is seen is a violation that asks for a token or for the mark.
- Where the system can't blur, as Android before 12, `reflection` is drawn as `color`.
- `color` needs `com.materialkolor:material-kolor-palette`, and `reflection` too, for those systems.

A design can also draw the glow by hand: a board with a layer blur and another copy of the image
inside. As both are always the same picture, they are one parameter, the one of the copy without the
blur:

- A blurred copy has a parameter of its own if no other layer draws its image, or if two layers draw
  it without a blur, as which one it copies isn't known.
- The board of the glow fills the component, with the constraints Left & Right and Top & Bottom, and
  its padding places the picture in it. It may go out of the component by that padding, to be lower
  than the picture: 6 lower and with a padding of 6 at the top, it is drawn 6 larger.

### Optional layers

A layer that some copies draw and others don't is optional in its component, and the screens pass
it only for the copies that draw it:

- **Hidden in a copy.** A layer that the main shows and a copy hides is drawn by default: a text,
  an icon, an image or a copy is nullable, `label: String? = null`, and a board or a group is a
  flag, `showDetails: Boolean = true`.
- **Hidden in the main.** A layer that the main hides, as the `subtitle` of a sidebar that only
  some copies show, is left out by default, with the same kinds of parameters: `subtitle: String? =
  null` and `showBadge: Boolean = false`. The copy of a screen that shows it passes it, as
  `subtitle = "Back office"` or `showBadge = true`, and a copy inside another component that shows a
  board passes `true` to its slot.
- **Hidden in some variants.** A text, an icon, an image or a copy that a variant hides and another
  one draws, and that no copy shows or hides, is only of the variants that draw it. The copy of a
  screen whose variant hides it can't show it: the check of the design says the variant that has it.
- A layer that can't be left out, as the value of a text field or a column of a grid, is a
  violation when it is hidden. An official `@material` component draws what its main shows, so the
  layers hidden in it aren't read.

```kotlin
Sidebar(logo = "Sample", menu = items) { … } // without subtitle
Sidebar(logo = "Sample", subtitle = "Back office", menu = items) { … }
```

### Screens

With `screens {}`, the boards named with the suffix `[narrow]` or `[wide]` are generated as one
composable per screen, which draws the board of the width of the window. The generator reads only
the layout, the tokens and the prototype of the boards:

- **Overlays.** `Share (dialog) [wide]` and `Share (sheet) [narrow]` are one overlay,
  `ShareOverlay`: a dialog where the screens are wide and a sheet from the bottom where they are
  narrow. `Menu (drawer) [narrow]` is a drawer from the start side, only narrow. The prototype
  links `open overlay` and `close overlay` open and close them over the screen, as the samples do.
- **Side panels.** `Help (panel) [wide]` and `Help (panel) [narrow]` are one overlay too,
  `HelpOverlay`: a panel at the end side of a wide window, over the screen and as high as the
  window, and a page as big as the window where it is narrow. The wide board is only the panel, and
  not the screen under it, and its width needs a sizing token, or it is a violation. The layers of
  both are placed as the ones of a screen: the board scrolls if it hugs its height, with the layers
  fixed when scrolling out of the scroll, as a field at the bottom, and may have pinned bars. Its
  narrow board may be a `(sheet)` instead:

  ```kotlin
  Column(modifier = modifier.width(SampleTheme.size.panel).fillMaxHeight()) { … }
  ```
- **Taller than the window.** A dialog, a sheet or a drawer scrolls whole if it doesn't fit. With
  its header and its buttons fixed when scrolling, they and its handle stay in sight and only the rest
  scrolls: do it in the ones with a list of data.
- **Menus.** `Orders - Sort (menu) [wide]` is a floating menu, `OrdersSortOverlay`. It opens under the
  layer that was clicked, with the same start, or over it if it doesn't fit there, and never out of
  the window, where it scrolls if it is taller. It has no dark behind, and closes with a click
  outside, with Escape or when an option opens something. Its board hugs its options in both
  directions, and one board is enough for every width: draw a `[narrow]` one only if it is as wide as
  the phone there. A board without a suffix that is narrower than any window, 320, and hugs its height
  is a menu too, and the check lists it to be renamed.
- **How they change.** What two screens have in common stays still, as the menu, the header and the
  tabs: the same component with the same texts, in the same place and with the same size. The rest of
  the screen that leaves fades out, and then the rest of the new one fades in, so the two contents
  are never seen at once. A tab that is chosen in only one of them fades. If something jumps or
  blinks, it isn't in the same place in both boards.
- **Details.** A screen that is opened from a layer that it doesn't have, as the row of an order, is
  a detail: what changes comes from the end side, and goes back to it. A tab or an entry of a menu is
  in both screens, so they are at the same level and nothing moves.
- **In the navigation of an app.** The samples do all of it with the generated
  `PenpotScreenMotion.kt`, which an app can use too: `PenpotScreenMotion` has the times and the
  transitions, `penpotScreen` and `penpotOverlay` add a screen and an overlay to the graph, and
  `PenpotScreenOverlays` draws the overlays, with only one dark behind. The next step of an overlay
  of the same kind takes its place, and `penpotNavigate` goes back to a screen that is already open
  instead of opening it twice, and takes `isDetail = true` for a detail:

  ```kotlin
  val overlays = remember(navController) { navController.penpotScreenOverlays() }
  NavHost(
      navController = navController,
      startDestination = "home",
      enterTransition = { PenpotScreenMotion.enter },
      exitTransition = { PenpotScreenMotion.exit },
      popEnterTransition = { PenpotScreenMotion.popEnter },
      popExitTransition = { PenpotScreenMotion.popExit },
  ) {
      penpotScreen(route = "home") { HomeScreen(…) }
      penpotOverlay(
          route = "share",
          narrow = PenpotOverlayPlacement.Sheet,
          wide = PenpotOverlayPlacement.Dialog,
      ) { ShareOverlay(…) }
  }
  PenpotScreenOverlays(overlays)
  ```
- **Links.** A link of the prototype on a copy is where its callback goes in the samples. One on a
  layer that the component calls a callback of its own for, as `back @clickable: button`, is where
  that one goes, as `onBackClick`, also if only a variant has the layer. The items
  of a list, as the options of a menu or of a tab bar, are of the caller, which draws them with
  `item: @Composable (T) -> Unit` and gives each one its own `onClick`. So the screen has no
  callback for them, its documentation says where each one goes in the design, and the items of the
  samples go there:

  ```kotlin
  /** @param option draws an item, which has its own click. In the design, `Home` goes to `Start`. */
  Menu(options = pages, option = { page -> Option(label = page.name, onClick = { open(page) }) })
  ```
- **Links between pages and files.** The links of the prototype only go to the boards of their page.
  `@navigate: Payments · Card`, in the name of the layer that is clicked, goes to that screen in any
  page of any file of `screens { files(…) }`, whatever they are called, and its code is the one of a
  link of the prototype. So link the boards of a page in the prototype, and use `@navigate` for the
  rest, also in the same file. A big file can then be split in several ones, by flow or by width:

  ```
  Orders · Detail [wide]              in the file Orders
  └─ content
     └─ pay @navigate: Payments · Card
  Payments · Card [wide]              in the file Payments
  Payments · Card [narrow]            in the file Payments, or in any other one
  ```

  - The value is the name of the screen without its width, as each width opens its own board. An
    overlay is its name alone, as `Share`, or with a kind, as `Share (dialog)`, which it needs if a
    screen has the same name.
  - The mark goes in the name of a copy, of a layer inside it, as `label @navigate: Home`, or of a
    `hotspot`. In a layer of a main, as the links of a sidebar, all of its copies have it until one
    of them has another name for that layer. In the annotation of a clickable main, it is the link
    of the copies without another one.
  - A link of the prototype wins over a `@navigate` on the same click. If they go to different
    screens, it is a fault of `penpotCheck`.
  - A screen that no file has, one with boards of the same name and width in several places, or a
    board without the suffix of a width are faults of `penpotCheck` too, with the board
    and the layer. The code is generated, and that click goes nowhere in the samples; with
    `strict()` the build fails. The names of
    the screens are unique in a design, so the fix of two with the same one is to rename one:

    ```
    Orders · Detail [wide]: `content › pay` has `@navigate: Payments · Crad`, which goes nowhere: no
    file of the design has a screen named `Payments · Crad`, so write the name of its board, without
    its width
    ```
- **Every click answers.** A click has a link of the prototype or one of the marks below, in the
  name of the clicked layer (in a copy too, and in the annotation of a main), and the generator
  doesn't guess the rest: a click without any is a fault, not a doubt. Several marks fit in one
  name, and the free text of a mark ends where the next one starts:

  | In the name of the clicked layer | The click |
  |---|---|
  | `pay @navigate: Payments` | Goes to the screen `Payments`, as a link of the prototype does |
  | `retry @navigate: Payments @state: Failed` | Goes to `Payments` showing its state `Failed`. A link of the prototype to the board `Payments · Failed` means the same |
  | `help @external: Help center` | Leaves the app, to a place named like that, and a link of the prototype says the screen it comes back to. Without that link it leaves for good, which is only reported |
  | `refund @missing: Refunds` or `refund @missing` | Goes to a screen that isn't drawn yet, with its name or without it |
  | `copy @action: copies the code` or `copy @action` | Does something that isn't a screen. Its text is the documentation of the callback, where the button is used. In the annotation of a main it is a fault: say it where the button is used |

  The boards have two marks after their width: `Orders [wide] @entry`, a screen or an overlay that
  the app opens from outside (also `@entry: <text>`), and `Payments · Failed [wide] @state`, a
  state of the screen that is its name without the last ` · …` (or `@state: <screen>`). A state is
  generated as a screen of its own. Switches, checkboxes, radios and text fields need no mark, and
  each row of a list has its own: nothing is taken from the rows beside it.
  Tabs without a link nor a mark in any of their group are options of the same screen, and the
  report lists them.
  - **Faults**, which with `strict()` fail the build, in every release build too, and else are
    warnings: a click without link nor mark; a link or `@navigate` to a screen that doesn't exist;
    `@state: X` on a screen without that state (the message lists the ones it has); `@navigate` with
    the name of a state board (write `@navigate: <screen> @state: <state>`); a screen or overlay that
    no click opens and has no `@entry` nor `@state`; a `@state` board whose screen doesn't exist; a
    state that lost a link that its screen has on a click that the state shows too; marks that
    contradict each other (`@action` with a link, `@missing` with a link, `@external` with
    `@action`); and `@missing: X` when `X` exists. Each message says the screen, the layer and what
    to write:

    ```
    Orders [wide]: `rows › item` has no link nor mark in `[narrow]` and `[wide]`: link it in the
    prototype, or write in its name `@navigate: <screen>`, `@external: <where>`, `@missing` or
    `@action`
    ```
  - **Only reported**, never a fault, also with `strict()`: the exits without return, and the states
    that no click opens (a state can be shown by something that isn't a click).
  - **Missing screens.** `screens { allowsMissing() }`, or `-Ppenpot.allowMissing=true`, makes the
    `@missing` clicks only lines of the report, which lists each missing screen once, with the clicks
    that ask for it, while the design isn't finished. `penpotGenerate` and `penpotCheck` both read
    it, and nothing else stops being a fault. Without it, `@missing` fails the strict build.
  - A variant of a component without `@clickable` isn't clicked: it has no hover, pointer, focus nor
    callback, and its copies need no destination (a link on one is a fault), while the variant that
    has it is. A screen under construction only answers for the clicks that its code has.
- **Flows.** A board that wraps its layers is a `FlowRow` or a `FlowColumn`, its gap across the
  flow spaces its lines, and the minimum and maximum sizes of its layers come from sizing tokens.
  As in Penpot, the lines break by the minimum sizes of the layers that fill the flow, not by
  their content, and each of those layers grows to fill its line.
- **Scroll.** A board whose height hugs its layers scrolls, keeping its gap, with the layers fixed
  when scrolling out of the scroll, at its top or at its bottom.
- **Menu at the side.** A board of a screen is a column, or a row of two layers: a menu marked with
  `@navigation`, and a column that fills the rest of the width. The menu is as high as the window
  and stays, and only the column scrolls, with its layers fixed when scrolling out of the scroll.
  Any other row is a violation.
- **Scroll only if needed.** A board of a fixed height is as high as the window. In a lower window,
  or with a larger font, its layers may not fit, so it scrolls them then, and only then: it has the
  height of the window, or the one of its layers if they are taller. The overlays do the same.

  ```kotlin
  Column(
      modifier = modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .height(IntrinsicSize.Min),
  ) { … }
  ```
- **Lines of texts.** No text is cut in silence, however small the window is or large the font of
  its user. How a text grows in Penpot says how it behaves where it doesn't fit, in the components
  and in the screens:

  | In Penpot | In the code |
  |---|---|
  | Auto width, as the label of a button | One line with an ellipsis: `maxLines = 1` |
  | Auto width, and a copy draws it on several lines | It wraps in all the lines it needs |
  | Auto height | It wraps in all the lines it needs |
  | Fixed, with the height of 2 lines | 2 lines with an ellipsis |
  | Marked as `title @lines: 2` | 2 lines with an ellipsis |

  All of them are drawn with one composable, the base text, with the name of the theme:
  `SampleBaseText`. It is public, so the texts that an app writes by hand can use it too, and none
  is cut in silence:

  ```kotlin
  // Two lines, and then an ellipsis
  SampleBaseText(text = trip.title, style = SampleTheme.type.title, maxLines = 2)

  // One line: it gets smaller down to that size, and then it takes another line. It has no ellipsis,
  // as half of an amount is another amount
  SampleBaseText(
      text = total,
      style = SampleTheme.type.display,
      maxLines = 1,
      smallest = SampleTheme.type.title.fontSize,
  )
  ```

  With `ellipsis = false` a text takes the lines that it needs, and with `ellipsis = true` one that
  gets smaller has it at its smallest size.

  A text of auto width wraps in every variant of its component if one of its copies draws it on
  several lines, in a screen or in another main, and a text that fits on one line stays the same.
  The placeholder of a text field follows the same rules.

  `@lines` works in the name of a text, of a main or of a screen, in the annotation of a main, as
  `@lines: 2` or `@lines: title = 2` if it has several texts, and in the name of a copy. Then those
  lines are a parameter of the component, and the other copies keep the ones of the design:

  ```kotlin
  Card(title = title, titleMaxLines = 2)
  ```

  A text that wraps also does it in the copies that Penpot draws on one line wider than their
  board, as the code never draws a text out of it: make them fill, with auto height, so the design
  shows it.

  A text that a copy draws on more lines than it can have is a violation: in a row with a layer
  that fills it, or before the one that gives way, as it would take its width; in a row that
  scrolls; in a board with the height of one line that can't grow; or fixed, before the lines of
  the copy. For example, ``text `label` is cut to 1 line, and it has 2 in `Home [narrow]`: it would
  take the width of text `price` in the root board: make text `label` fill the width of its row in
  the main, with auto height``.
- **Rows that give way.** When the layers of a row of one line don't fit in it, one of them gives
  way, with `weight(1f, fill = false)`, and the others stay whole. It is the first one with a text
  that wraps in a copy, else the first one that isn't a value, else the first one; the last layer of
  a row already has the width that the others leave. A value has no fewer digits than letters, as
  `1.290 €` or `18 / 30`, so in `Total … 1.290 €` the label ends with an ellipsis. With enough
  room, the row is the one of the design. No layer gives way in a row of equals, three or more
  copies of the same component, as the chips of the days of a week: the last ones have the width
  that the others leave.
  The layers of a row of equals have the edges of Penpot, which rounds each edge and not each size,
  as the boxes of a code: the row is a function of its file, `…EqualSharesRow`.

  The generator can't know if the layers that stay whole fit in every window: if they are wider
  than it, as four figures in a row with a large font, the one that gives way has no width left.
  Make that row wrap in Penpot, and test the screens in a small window with a large font.
- **Minimum heights.** A board with texts and a sizing token as its height is at least that high,
  and grows with its texts: `heightIn(min = size.control.md)`, or `defaultMinSize` in the root of a
  component, so a copy can still be smaller than its main. Not one with a picture, which keeps the
  size of the design, so its texts need room for a larger font, nor a copy smaller than its main where its texts fit with a font of 200 %.
- **Horizontal scroll.** A row of one line scrolls the layers that don't fit in its width, with
  `horizontalScroll(rememberScrollState())`, as a row of filter chips with more chips than fit:
  - with `@scroll: horizontal` in its name, as `filters @scroll: horizontal`, even if its layers
    fit in the design, as the app may have more of them, or longer texts;
  - without the mark, when its layers are wider than it in the design and Penpot clips them, with
    *Clip content* on, as it does by default. A row that shows its content out of it, or whose
    layers fill it, doesn't scroll.

  Only a row that fills its parent or has a fixed width scrolls: a marked row whose width hugs its
  layers is a violation, as they always fit, and so are a marked row inside another one that
  scrolls, which gives it no width, and a layer that fills the width of a row that scrolls. Its
  padding scrolls with its layers. A row aligned to its end whose layers don't fit shows the last
  ones, as the tabs of a page with the last tab chosen: the app starts there, with
  `rememberScrollState(initial = Int.MAX_VALUE)`, and it scrolls back to the first ones. A copy
  aligned to its end passes that state to its component. A copy scrolls whole in its place with the mark in its name, as
  `chips @scroll: horizontal`; see [Annotations](#annotations).

  ```kotlin
  Row(
      modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(start = SampleTheme.space.md, end = SampleTheme.space.md),
      horizontalArrangement = Arrangement.spacedBy(SampleTheme.space.sm),
  ) { … }
  ```
- **Pinned bars.** A layer of a board with an absolute position is pinned over the screen by its
  constraints, at the top or at the bottom of the board, or of its status or navigation bar, and
  the content scrolls under it with its height as padding, as in a `Scaffold`. A layer away from
  an edge needs a board with padding tokens for its layers. When the bar is over the content, the
  content starts (or ends) with a copy of a component marked with `@bar-inset`, as high as the bar,
  so the board shows what the app shows: the app draws it as a `Spacer` of the bars' padding.
- **Names.** The copies of a board are named apart, as `button / save` and `button / cancel`:
  each one is a parameter of the screen, so two copies with the same name are a violation. The
  copies with the same name in the boards of other screens have the same values. Copies in several
  boards of a screen may share a name, as the `head` of each section, while their clicks do the
  same: if they say another fixed text, draw another icon or link to another screen, they are a
  violation, as they would call one callback, and each one needs its name, as `trips head` and
  `notes head`. The items of a list aren't, as the app gives each one its click.
- **Marks of copies.** A mark in the layer name of a copy, after its name, says what only that
  copy is, over the marks of its main, and isn't part of the name: `status @text-field:
  multiline` is the copy `status` of a field whose text wraps, as `singleLine = false`, while the
  component, marked as `@text-field`, keeps its text on one line. See [Annotations](#annotations).
- **Hidden layers.** A layer that a copy hides is optional in its component and null in the
  screen, a layer hidden in the main is passed only by the copies that show it (see
  [Optional layers](#optional-layers)), and the items of a list that a copy hides aren't drawn.
- **Stacks.** A board without a flex layout whose layers overlap, as a label over a picture, is a
  `Box`: each layer is placed by its constraints, at an edge, at the center or stretched between
  both edges. A layer away from that place needs a board with padding tokens for its layers, and
  a layer pinned to scale is a violation.
- **Widths of the items of a row.** A copy can give the items of a list that is a row, as the cells
  of a table or the tabs of a control, other widths than its main: fill, hug, or a sizing token. The
  component then takes the modifier of each item, by its index:

  ```kotlin
  TableRow(
      cells = cells,
      cellModifier = { index ->
          when (index) {
              0 -> Modifier.weight(1f)
              else -> Modifier.width(SampleTheme.size.cell)
          }
      },
      cell = { … },
  )
  ```
- **Lists.** A flex board of a screen named with `[]`, as `rows[]`, is a list of the app, as the one of
  a component: a parameter with its items and another one that draws each one, so the app shows as many
  as it has. The layers of the design are the items of its sample, with their links. Lists with one
  name in a screen take the one of the board that they are in. Marked with `@string`, as `rows[]
  @string`, its rows are always the ones of the design, and they are drawn as any other layers:

  ```kotlin
  TripsScreen(
      todayRows = today,
      todayRow = { trip -> TripRow(title = trip.name, onClick = { open(trip) }) },
      …
  )
  ```
- **Items of each width.** A list is one parameter of the screen, with one lambda for its items. If
  the boards draw them in another way, as a row with its button under the texts in the narrow one and
  at the end in the wide one, the lambda of the app reads its width, as the samples do.
- **Corners of copies.** A copy with other radius tokens than its main, as a picture without
  rounding inside a rounded board, passes them as the `shape` of its component.
- **Paints.** The fill, the corners and the shadow of a board come from color, radius and shadow
  tokens.
- **Fixed sizes.** A width or a height is fill, hug, or fixed with a sizing token; a fixed one
  without a token is a violation, in the components and in the screens, as the generated code
  would drop it. The root of a component may stay fixed without a token: that size is its
  caller's, so every copy that keeps it, in a component or in a screen, has to say it. For
  example, a copy `next` of a `button` whose main is 320 wide without a token, kept at 320 in the
  row `actions`, is `` `actions › next`: width 320 is fixed without a sizing token, and `Inputs /
  button` leaves its width to the layout it is in, so the screen would drop it: apply a sizing
  token to its width, or make it fill or hug ``. Along the height, only a main that spreads its
  layers with `space-between`, or has a layer that fills it, leaves its height to its copies; any
  other fixed height of a root is already a violation of its component. These are not violations:
  - the boards of the screens and of the overlays, whose size is the window's;
  - the copies of a main with a sizing token, a minimum or a maximum on that axis, whose size
    the component owns;
  - the official components of Material 3, marked with `@material`, whose size is Material's;
  - the icons and the images, sized by their drawings, and the layers marked as slots, sized by
    their caller;
  - the height of a fixed text, which is its lines of its typography, and the width of an `fr`
    column, a progress fill or a board with the proportion lock, which follow their layout.

  With the proportion lock of Penpot, a board or a copy that fills its width and has a height
  without a token keeps its ratio, in components and in screens: a cover of 800 by 320 is
  `fillMaxWidth().aspectRatio(800f / 320f)`. With a sizing token, its height is the token.

  A component written by hand, skipped or with a mark of the project, has no size of Penpot, so a
  copy that keeps a fixed size of its main without a token is a violation along both axes.
- **Copies that hug.** A copy that hugs its width in a screen, of a component with a layer that
  fills it, is as wide as its layers, as in Penpot, and not as the space that it gets. For example,
  the copy `figures` of a `figures-row`, whose main is 360 wide and has a row that fills it, next to
  `total` in a row that wraps, is `FiguresRow(modifier = Modifier.width(IntrinsicSize.Max), …)`:
  both are in one line when they fit, and the figures wrap when they don't.

```kotlin
penpot {
    screens {
        files("00000000-0000-0000-0000-000000000001")
        strict() // fails the build with every screen that breaks a rule
        allowsMissing() // the clicks marked `@missing` are only reported
    }
}
```

### Screens under construction

A big design has many screens before all of them can be generated. With `@under-construction` in
the name of its board, after its width, as `Trips [wide] @under-construction`, a screen draws only
its navigation, with a notice in the place of the rest. So the whole app can be run from the first
day, and removing the mark from a board generates it whole. The mark isn't part of the name of the
screen, each width has its own, and the boards of the overlays take it too, as `Share (dialog)
[wide] @under-construction`.

- **Navigation.** What stays is what is marked: with `@navigation` in the annotation of a main, as
  the sidebar, or in the name of a copy or of a board of the screen, as `tabs @navigation`. The
  bars of the system, marked with `@status-bar` and `@navigation-bar`, stay too. A layer stays
  whole or not at all, so mark the header of a dialog with its button to close it. It keeps its
  place, its size, its clicks and its marks, and what is pinned stays pinned. The boards around it
  only place it: their paddings, gaps, fills and corners without a token are ignored. A screen
  without `@under-construction` ignores `@navigation`.
- **What isn't checked.** The rest of the board isn't generated, so nothing of it is a violation,
  whatever it is. The components are checked as always, also the ones that only it uses. The rest is
  in the design, and `penpotCheck` says its faults (see
  [Check of the design](#check-of-the-design)).
- **The notice.** It is a component with `@under-construction` in the annotation of its main, one
  in the project: a screen under construction without it, or two components with the mark, are a
  violation. It is in the center of the room of the layers that aren't drawn, or of the largest of
  their rooms. Its texts are the ones of its main, and not parameters of the screens. A main whose
  width has no token fills that room.
- **Its variants.** The notice may have one for each place: the one with a value named as the kind
  of the overlay, `dialog`, `sheet`, `drawer`, `panel` or `menu`, or else as the width, `narrow` or
  `wide`, or else
  `page` in a screen, or else the first one. A panel is as narrow as a phone, so it has the one of
  `narrow` at both widths.
- **Menus.** A menu whose layers are all navigation is drawn whole, without the notice.
- **Its buttons.** A board named `destinations[]` in the notice has a copy of a component marked
  with `@clickable: button`. The screens have one for each screen or overlay that only the layers
  that aren't drawn go to in the prototype, with its title or its name as the text, so every screen
  can be reached, and one that goes back if only they do, as the `Cancel` of a dialog, with its text,
  or `Back` if it has none. Without any of them, that list isn't drawn, nor the board named `destinations` around
  it, which is the place of a caption as "Meanwhile, you can go to":

  ```
  notice                  @under-construction
  ├─ picture
  ├─ title                Under construction
  └─ destinations
     ├─ caption           Meanwhile, you can go to
     └─ destinations[]
        └─ destination    a copy of Actions / button
  ```
- **Titles.** A button says the name of its screen in Penpot, as `Trip - Detail`, or the text of
  `@title` in the name of its board, after its width, as `Trip - Detail [wide] @title: Your trip`,
  next to `@under-construction` in any order. The title goes up to the next mark, and one board of
  the screen is enough: another one in its other board, or an empty one, is a violation. It isn't
  part of the name of the screen, which the callbacks keep, as `onTripDetailClick`.

`Trips [wide] @under-construction`, with a sidebar marked with `@navigation` and a list whose rows
go to `Trip - Detail`, is:

```kotlin
TripsScreen(
    pages = pages,
    page = { page -> Link(label = page.name, onClick = { open(page) }) },
    onTripDetailClick = { navController.navigate("trip") }, // the button of the notice
)
```

The parameters are the ones of the navigation, named as in the whole screen, and a callback for
each button of the notice, `on<Screen>Click`. The code that calls the screen is written once: when
the mark leaves, those callbacks leave and the parameters of the content come, without defaults, so
the compiler says each thing that is missing, and what the navigation has stays the same. Only a
name that the content repeats changes, as two layers can't have the same one.

The samples and `PenpotScreensNavigation` have these screens as the other ones, with the links of
the buttons, but not the references of their boards (see [Screen references](#screen-references)).
The report `screens.txt` lists the boards under construction, and it has a warning for each one
where only what isn't drawn goes back, if the notice has no buttons. As in every board that is as
high as the window, a calendar can't be beside a layer that fills the height that is left, as the
notice does: its size isn't known before it is drawn.

### Strings of the screens

The texts of a screen are its parameters. With `strings {}`, the fixed ones, as titles, buttons,
labels and hints, are strings of the resources of Compose Multiplatform instead, in the language of
the design, and only the data, as names, amounts and dates, stays as parameters. So the design has
one language, and the app has the ones that its strings are translated to:

```kotlin
plugins {
    id("org.jetbrains.compose") // its resources, and their class `Res`
}

penpot {
    screens {
        files("00000000-0000-0000-0000-000000000001")
        strings {
            languages("es") // checks it although it has no file yet
            directory("common/main/composeResources") // src/commonMain/composeResources by default
            fileName("penpot_strings.xml") // strings.xml by default
            strict() // fails the build when a translation isn't complete
        }
    }
}
```

A screen with the title `Trips`, a text `city @data` that says `Lisbon`, and the
buttons `save` and `cancel` is:

```kotlin
// Without strings {}
TripsScreen(title = "Trips", city = trip.city, saveLabel = "Save", cancelLabel = "Cancel")
// With it
TripsScreen(city = trip.city)
```

- **Fixed or data.** Without marks, an amount, a date, an hour, an email, an address of the web,
  what is written in a field and the texts of the lists, the boards named with `[]`, are data. The
  other ones are fixed, also the labels and the placeholders of the fields. The error of a field is
  a string that the app chooses.
- **Marks.** `@data` and `@string` correct it, in the annotation of a main for all of its copies,
  as `@data` in the one of an avatar, `@data: title, meta` in the one of a card, or `@string` in the
  one of a tab, whose lists are fixed options; or in a name, as the text `title @data`, the copy
  `row @string: title` or the board `rows[] @string`. The nearest mark to the text wins, first the
  ones of the screen and then the ones of the mains.
- **Options.** With both marks, `@data` and `@string`, a text is a string that the app chooses, as
  the label of a status: it is in the strings, and a parameter of the screen. What its copy looks
  like goes with those words, so its variants, except its `state`, are parameters too, null for the
  ones of the design: `stateLabel = "Late", stateKind = StatusChipKind.Danger`.
- **Data inside a text.** The mark has the text with its data between braces, and the design keeps
  the example. With a quantity, `@plural` has the text for one and the one for the others, and the
  first data is the quantity:

  | Text | Name of the layer | String | In the screen |
  |---|---|---|---|
  | `12 of 48 seats` | `seats @string: {taken} of {total} seats` | `%1$d of %2$d seats` | `seatsTaken: Int, seatsTotal: Int` |
  | `3 nights` | `nights @plural: {count} night \| {count} nights` | `%1$d night`, `%1$d nights` | `nightsCount: Int` |

  A text that isn't as its mark is a violation.
- **What can't be told apart.** Words with a number or with something between quotes, as `Step 2 of
  4` or `Delete “Lisbon”?`, stay as parameters, also with a `@string` that is of a whole component
  or board and doesn't name them, so a number never ends in a string. The report `screens.txt` lists them until a mark
  says what they are, once for all of their boards. It also lists the texts of the lists without a
  mark, which may be fixed options, and the strings that may be data: the ones that look like a
  name, as `Jane Doe`, and the layers of a component with many texts.
- **Keys.** A short label, of 3 words at most, of a copy has the key of its text, so the same one is
  translated once: `save`, `forgot_password`. So do the texts of the items of a list, with up to 6
  words of a long one, as the items have the same layers. The other ones have the key of their
  place, as `payments_record_hint`, which stays when their text changes, and a state of a screen, as
  `Payments - Empty`, shares the ones of `Payments`. `@string: payments.record` gives a text its own
  key, `payments_record`, as when a word is another one in other languages. Two different texts with
  one key are a violation.

#### Translations

`penpotGenerate` writes the strings of the design in `values/strings.xml`, in the build directory, and
Compose reads them from there together with the resources of the project: nobody edits them, change
the texts in Penpot. A file of the project with the same name is an error, so give the strings another
name with `strings { fileName("penpot_strings.xml") }`.

The translations are the files of the project, `values-es/strings.xml`, in the resources of Compose.
The plugin never writes them. `penpotCheck` compares them with the strings of the design:

- A translation that would be drawn wrong, as one that loses its data or writes `\'`, is a fault.
- A string that has no translation, or a translation of a string that no screen has, is a warning,
  and a fault with `strings { strict() }`. A missing translation is drawn in the language of the
  design.
- `strings { languages("es") }` checks that language although its file doesn't exist yet.

```
Translation `es` > payments_record_hint: It has no translation of `Only the amount is needed.`
Translation `es` > old_title: No screen has this string: remove it
```

The files are the ones of the resources of Compose, so any tool that reads them, or an edit in the
repository, translates them. In a tool, choose its format of Compose Multiplatform if it has one, as
Weblate does, and not the one of Android, which writes `\'` for an apostrophe: Compose draws the
backslash, and `penpotCheck` fails.

#### Texts that don't fit

The samples have the strings of the current locale, so a screenshot test draws them in each
language. With `LocalPenpotLongStrings`, the strings are 30 % longer and with accents, as `[Sàvé
ùn]`: what is cut doesn't fit, and what has no accents isn't a string:

```kotlin
Locale.setDefault(Locale.forLanguageTag("es")) // on the JVM
setContent { SampleTheme { sample.content(Modifier) } }

setContent {
    CompositionLocalProvider(LocalPenpotLongStrings provides true) {
        SampleTheme { sample.content(Modifier) }
    }
}
```

### Annotations

The marks of a component are the lines of the annotation of its main that start with `@`; the
other lines are free text. A copy has them in its layer name, after its name, as `from @focus:
start`: they say what only that copy is, over the marks of its main, and aren't part of its name.
The copies inside a main have them in the name of the copy in the main, and the screen that draws
that copy in its slot does what they say. The generator reads them with the same rules in both
places, and nothing is inferred: the Tab order is the order of the layers, and the focus and Enter
only do what the marks say.

| Annotation | On a main | On a copy | Example |
|---|---|---|---|
| `@codegen: skip` | It isn't generated, and its copies are slots written by hand | A violation: it says how the component is generated | `@codegen: skip` |
| `@clickable`, `@clickable: button`, `tab`, `checkbox`, `radio` or `switch` | It is clicked whole, with that role | A copy of a component that isn't clicked is clicked whole with `@clickable` or `@clickable: button`, with a callback of the screen. The other values, or a component clicked otherwise, are a violation | `banner @clickable: button` |
| `@clickable` or `@clickable: button` in the name of a board inside a main, after its name | The board is clicked, with a callback of the component named after it, as `onMinusClick`, as a board with a click interaction in Penpot; `button` gives it the role of a button. The other marks, the other values, or a layer that isn't a board are a violation | The copies of its component take the callback | `minus @clickable: button` |
| `@scroll: horizontal` | Its root, a row of one line, scrolls the layers that don't fit in its width, with a `scrollState` parameter. The same mark in the name of a board inside the main, after its name, makes that row scroll, with a parameter as `chipsScrollState`. A column, a row that wraps or a layer that fills the row is a violation | That copy scrolls whole in its place, with `horizontalScroll`: its width fills its parent or is fixed, or it is a violation. In the name of a board of a screen, that board scrolls (see [Screens](#screens)); a board of a screen takes no other mark, except `@calendar: year` and `@navigation` | `filters @scroll: horizontal` |
| `@not-clickable: <layer>` | The copy `<layer>` inside it isn't clicked | `@not-clickable`, without a layer, in a copy of a screen: it isn't clicked, though its component is | `@not-clickable: action` |
| `@text-field`, `@text-field: email`, `number`, `amount`, `phone`, `search`, `password`, `code` or `multiline` | Its text is edited, with the keyboard and the lines of that field. An `amount` is a number with decimals. The value is always a `String` | A copy of a field that isn't a password nor a code edits another one: `multiline` wraps its text, `@text-field` keeps it on one line, `search` has a search key, `email` and the others have their keyboard, `password` hides it with dots. `code` is a violation | `notes @text-field: multiline` |
| `@enter: next` or `@enter: submit` | The action key of its field: `next` moves the focus to the next layer that takes it, `submit` clicks the button of the board. On a `@clickable: button`, `@enter: submit` makes it the button that Enter clicks | The same, for that copy only. A copy of a password gives it to the field in its slot | `password @enter: submit` |
| `@focus: start` | The copy of it has the focus when its screen or overlay opens | That copy has it | `from @focus: start` |
| `@not-focusable: <layer>` | The clicked board or the copy `<layer>` inside it is still clicked, but the focus of the keyboard skips it, as the − and + of a stepper | The focus skips the content of the slot `<layer>` of that copy. A layer that isn't a slot is a violation | `@not-focusable: minus` |
| `@select-on-focus` | Its field selects all of its text when it gets the focus, with a key or with a click, so typing replaces it. The next click places the cursor | That copy selects it. Only on a `@text-field` | `count @select-on-focus` |
| `@focused` or `@focused: <number token>` | The variant `focused` of a `@text-field` is drawn while it has the focus, and it isn't a parameter. The token has the milliseconds of the change. With `@focused: state = typing`, it is that variant, and `@focused: state = typing \| motion.fast` says both (see [Text fields](#text-fields)) | A violation: it says how the component is generated | `@focused: motion.fast` |
| `@error: <text>` | The variant `error` of a `@text-field` is drawn while its parameter `error`, the message that `<text>` shows, isn't null. With `@error: supporting \| state = wrong`, it is that variant (see [Text fields](#text-fields)) | A violation: it says how the component is generated | `@error: supporting` |
| `@scaled: <property> = <value>` | The variants with that value are smaller drawings of the component, which no code chooses, as the months of a phone: Penpot can't scale a copy (see [Calendars](#calendars)) | A violation: it says how the component is generated | `@scaled: size = compact` |
| `@key: <key> = <action>`, one line for each key | A key does that while its field has the focus, before its own handling. The keys are `arrow-up`, `arrow-down`, `arrow-left`, `arrow-right`, `enter`, `escape`, `tab` and `shift-tab`; the actions are `increment` and `decrement`, which step the number of the field by one between `minValue` and `maxValue`, `next` and `previous`, which move the focus, `submit`, which calls `onSubmit`, and `dismiss`, which calls `onDismiss`. Another key or action, a key twice, `@key: enter` with `@enter`, or a component that isn't a `@text-field` is a violation | The same, for that copy only, over the keys of its main. `submit` clicks the button of the board, as `@enter: submit` | `@key: arrow-up = increment` |
| `@lines: <number>` or `@lines: <text> = <number>` | The text, its only one or `<text>`, has that many lines at most, with an ellipsis. The same mark in the name of a text, of a main or of a screen, limits that text, and no other mark is read there. A number under 1, a text that isn't there, or two numbers for one text are a violation | That copy limits it, with a parameter of its component, as `titleMaxLines` | `card @lines: title = 2` |
| `@collapse: <text>` | Its copies hide that text, next to an icon, where their row has no room for it | The copy hides it, as the "+ New" of a header, which is only its "+" in a narrow window (see [Buttons in a narrow row](#buttons-in-a-narrow-row)) | `new booking @collapse: label` |
| `@shrink: <text> = <typography token>` | The text gets smaller to fit on its line, or on its `@lines`, from its own size down to the one of that token, and takes more lines only if it doesn't fit then, always whole, as the total of a card in a narrow window. A text that isn't there, a token that isn't a typography one, or one that isn't smaller than the text is a violation | A violation: it says how the component is generated | `@shrink: value = type.title` |
| `@spin` | All of it turns forever, a turn each second, as what says that something is loading. The same mark in the name of a layer or of a copy inside the main, also of an icon, turns only that one. It is still if the system has no animations. A circle of one color, which looks the same while it turns, is a violation: draw an arc | That copy turns | `spinner @spin` |
| `@calendar: month`, `week` or `months` | It is a calendar of real dates: a month that is swiped, a week that is swiped, or the 12 months of a year (see [Calendars](#calendars)). Without a value, or with another one, it is a violation that lists the views | A violation: it says how the component is generated. In the name of a board of a screen, `@calendar: year` is the scroll of the months of every year | `@calendar: month` |
| `@navigation` | Its copies are navigation, as a sidebar or a bar of tabs: they stay in the boards marked with `@under-construction`, and nothing changes in the other ones (see [Screens under construction](#screens-under-construction)) | That copy is navigation. The same mark in the name of a board of a screen, for all of it | `tabs @navigation` |
| `@under-construction` | It is the notice of the screens under construction, one in the project | A violation: it is a mark of a whole screen, in the name of its board, after its width, which then draws only its navigation and the notice (see [Screens under construction](#screens-under-construction)) | `Trips [wide] @under-construction` |
| `@title: <text>` | A violation: it is a mark of a whole screen, in the name of its board, after its width | A violation too. In the name of the board of a screen or an overlay, it is what the buttons of the notice that go to it say, instead of its name (see [Screens under construction](#screens-under-construction)) | `Trip - Detail [wide] @title: Your trip` |
| `@navigate: <screen>` | Its copies go to that screen, of any Penpot file, on a click, if they have no other link (see [Screens](#screens)). It has to be clickable, or it is a violation. The same mark in the name of a layer inside the main, as `back @navigate: Home`, is as a click interaction in Penpot, whose link all of its copies have | A click on that copy goes to that screen. The same mark in the name of a layer inside it or of a `hotspot` | `pay @navigate: Payments · Card` |
| `@accessible-name: <text>` | What it is for who can't see it, for a clicked thing without words, as an arrow (see [Names for screen readers](#names-for-screen-readers)). The same mark in the name of a clicked board inside the main | That copy says it, instead of its component. Without a text it is a violation | `previous day @accessible-name: Previous day` |
| `@state`, `@external: <where>`, `@missing`, `@missing: <screen>`, `@action`, `@action: <text>`, with `@navigate` | The same marks in the name of a layer inside the main say where that click goes, as `@navigate` does. `@action` isn't allowed there: it is said where the button is used | What the click of that layer does (see [Screens](#screens)) | `help @external: Help center` |
| `@entry`, `@entry: <text>`, `@state`, `@state: <screen>` | A violation: they are marks of a whole screen, in the name of its board, after its width | A violation too. In the name of a board of a screen, `@entry` says that the app opens it from outside, and `@state` that it is a state of another screen (see [Screens](#screens)) | `Payments · Failed [wide] @state` |
| `@data` or `@data: <texts>` | With `strings {}`, its texts, or the ones named, are data, so they are parameters of the screens (see [Strings of the screens](#strings-of-the-screens)) | The texts of that copy are. The same mark in the name of a text, or of a board of a screen for all of its texts | `title @data` |
| `@string`, `@string: <texts>`, `@string: <key>` or `@string: <text with {data}>` | With `strings {}`, its texts, or the ones named, are fixed, also in a list. With a key or a text with data, for its only text, or for one as `title = payments.record` (see [Strings of the screens](#strings-of-the-screens)) | The texts of that copy are. The same mark in the name of a text, or, without a value, of a board of a screen for all of its texts | `seats @string: {taken} of {total} seats` |
| `@plural: <one> \| <others>` | With `strings {}`, its only text, or one as `seats = <one> \| <others>`, is a string with a quantity (see [Strings of the screens](#strings-of-the-screens)) | The text of that copy is. The same mark in the name of a text | `seats @plural: {count} seat \| {count} seats` |
| `@animation` | Planned, not generated yet: the motion of a component with motion tokens | Planned | |
| `@material: <component>` | It is that official component in the theme of Material 3 | A violation: it says how the component is generated | `@material: NavigationBar` |
| `@glow: reflection` or `@glow: color` | Its picture has a glow made of itself: the same picture blurred, or its main color, with the offset, the blur and the opacity of its drop shadow (see [Pictures and their glow](#pictures-and-their-glow)). It is written in the name of the layer of the picture, or, for the only picture of the main, here. A layer without a picture or without a drop shadow, or another value, is a violation | That picture has it | `photo @glow: reflection` |
| `@shadow-from-image` | Its drop shadows take the color of its photo | A violation: it says how the component is generated | `@shadow-from-image` |
| A mark of the project, as `customMarks("heatmap")` | It is written by hand, and its copies are slots | That copy is written by hand: a slot of its component, or a parameter of its screen. A copy of an image too, for a picture that is data, as a QR: the samples show the one of the design | `map @heatmap` |

- **Enter.** A field with `@enter: submit`, or `@key: enter = submit`, clicks the only
  `@clickable: button` of its board, a screen or an overlay. When the board has several, it
  clicks the one with `@enter: submit`, in the name of its copy or in the annotation of its main.
  A board without one, or with several and none or more than one marked, is a violation. `@enter`
  on a field of several lines is a violation too, as Enter writes a new line there. For example,
  in a board with the copies `password @enter: submit`, `sign in @enter: submit` and `cancel` of
  a `@clickable: button`, Enter in `password` clicks `sign in`:

  ```kotlin
  Field(
      value = passwordValue,
      onValueChange = onPasswordValueChange,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { onSignInClick?.invoke() }),
  )
  ```

  Without `@enter: submit` in `sign in`, the board has two buttons and none marked, a violation.
- **Focus.** The focus starts in one copy of a board, so two copies with `@focus: start` are a
  violation.
- **Clicked layers.** The boards inside a main are clicked with `@clickable` in their names, and
  the focus skips the ones that its annotation names with `@not-focusable`. A stepper whose boards
  are `minus @clickable: button`, the text `value` and `plus @clickable: button`, and whose
  annotation has `@not-focusable: minus` and `@not-focusable: plus`, takes a callback for each one,
  which a click calls while Tab goes from field to field:

  ```kotlin
  Stepper(value = "3", onValueChange = {}, onMinusClick = {}, onPlusClick = {})
  ```

- **Keys.** A stepper whose main has `@text-field`, `@select-on-focus`, `@not-focusable: minus`,
  `@not-focusable: plus`, `@key: arrow-up = increment` and `@key: arrow-down = decrement` is
  generated as:

  ```kotlin
  Quantity(
      value = countValue,
      onValueChange = onCountValueChange,
      onMinusClick = onMinusClick,
      onPlusClick = onPlusClick,
      selectOnFocus = true, // the default, from its main
      minValue = 0, // the defaults: 0 and Int.MAX_VALUE
      maxValue = 99,
  )
  ```

  Its value is the text of the field, and `increment` steps `value.toIntOrNull() ?: 0`. A text
  that is alone in its box, as this number, stays where the box has it, in the middle, while it is
  edited, and a click anywhere in the box reaches it. The box is wider when the number needs it, as
  with a large font.
- **Parameters.** A copy passes what its marks change to the parameters of its component, whose
  defaults are what its main does: `singleLine`, `keyboardOptions`, `keyboardActions`,
  `visualTransformation` and `selectOnFocus` of a field, `minValue` and `maxValue` of a field with
  `increment` or `decrement`, `onSubmit` and `onDismiss` of a field with `submit` or `dismiss`,
  and the `modifier`, with `focusRequester`, `clickable`, `onKey` or
  `focusProperties { canFocus = false }`.

### Penpot Blueprint

[Penpot Blueprint](https://github.com/JavierSegoviaCordoba/penpot-blueprint) is a plugin of Penpot
where people choose what each layer is, instead of writing marks. It saves it in the layers, and
`penpotGenerate`, `penpotAnalyze` and the rest of the tasks read it from the same download, without any
configuration. A design can have marks, Blueprint, or both: what Blueprint says of a layer takes the
place of the marks that say the same thing there, and a design without Blueprint is read as always.

| Blueprint | As the mark |
|---|---|
| `text` fixed, with its key and its data, or data. A fixed one that the app chooses among several | `@string`, `@plural`, `@data`. With `chosen`, `@data` and `@string` together |
| `accessibleName`: what a thing without words is for a screen reader | `@accessible-name` |
| `room`: the lines, and ellipsis, smaller or only its icon | `@lines`, `@shrink`, `@collapse`. The token of `@shrink` is its `smallest`, or else the smallest typography of the design |
| `click` to a screen of any file, an action or a link | `@navigate`, `@action`. A link is `@action: opens <url>`: the app opens it |
| `click` as a button, a tab, a checkbox, a radio or a switch | `@clickable: <role>`, a button without it |
| `click` that leaves the app, and the screen that it comes back to | `@external: <where>`, with the `@navigate` of that screen |
| `click` to a screen that isn't drawn yet | `@missing` or `@missing: <screen>` |
| `click` taken away in a copy | `@not-clickable` |
| `field`: the type, the text and the variant of the error, the variant of the focus and the token of the time of its change, select all | `@text-field` with its type, `@error: <text> \| <property> = <value>`, `@focused: <property> = <value> \| <number token>`, `@select-on-focus` |
| `keyboard`: starts here, Enter, the arrows step, what each other key does, Tab skips it | `@focus: start`, `@enter`, `@key`, `@not-focusable` |
| `effects`, `scroll`, `calendar`, `responsive` | `@spin` and `@glow`, `@scroll`, `@calendar`, `@scaled`. The glow `shadow` of a component is `@shadow-from-image` |
| `list` | `[]` at the end of the name |
| `native` with Material | `@material`, with the component that its clicks and its lists say |
| `custom` | The mark of `customMarks` with that name, as `@route-map` for `Route map`, or else `@codegen: skip` |
| `navigation`, `notice`, `systemBar` | `@navigation`, `@under-construction` in the component that is the notice, and `@status-bar`, `@navigation-bar` or `@bar-inset`, which need no `customMarks` |
| `screen`: its name, size, kind, state, title, outside, under construction | The name of the board, as `Orders · Paid (dialog) [wide]` or `Menu (drawer) [narrow]`, with `@state`, `@title`, `@entry` or `@entry: <text>`, and `@under-construction` |
| `screen` taken away, as in a sheet of icons or a page of notes | Nothing: that board is skipped, whatever its name is, but not the mains in it. A click that goes to it is a fault |
| `description` | Nothing: it is free text |

- **Copies.** A copy has what its component says, and only says what is different in it. A copy can't
  take away everything, as the Enter key of its component: that is a fault with what to do.
- **Words of a copy.** When a component says that its text is fixed and a copy writes other words
  there without saying what they are, a value, as `48.00 €`, is data; words with a number or a quote,
  as `Day 2`, are data too, with a warning; and the rest is another fixed text, or another one of the
  strings with `chosen`. A mark in the name of the text, of the copy or of a board around it says it
  first.
- **Translations.** With `strings {}`, the strings that Blueprint has in other languages are generated
  next to the ones of the design, as `values-es/strings.xml`. A file of the project with that name is
  an error, as with `values`: keep the translations in one place.
- **Faults.** Data that can't be read is always an error, with the layer and why. What Blueprint can
  say and the code doesn't have yet is told in the build: a warning if the code does something near it,
  as a picture that appears with a fade, which is shown at once, and a fault that `strict()` fails with if it is lost.
- **Dates.** A `field` of a `date` has the keyboard of a text: the ones of numbers of some phones have
  no separator.
- **No mark is needed.** Blueprint says all that the marks say, so a design can have none. A board named
  `(drawer)` that Blueprint opens as a `panel`, as its first version had no drawer, is still a drawer,
  with a warning: choose `drawer`.

### Calendars

The mark `@calendar` generates a calendar of real dates from the drawing of one. Its days are
drawn by [Calendar](https://github.com/kizitonwose/Calendar) by Kizitonwose, which depends on no
Material. A build with a `@calendar` adds `com.kizitonwose.calendar:compose-multiplatform` and
`org.jetbrains.kotlinx:kotlinx-datetime` to `commonMain`, so there is nothing to declare.

| View | Where | What is drawn | What is generated |
|---|---|---|---|
| `@calendar: month` | The annotation of a main | A row with 7 texts, `weekdays[]`, and a row with 7 copies of a day for each week, `weeks[]` | `Month`, a month that is swiped to the next one, and `MonthYears`, if its main has a minimum width with a sizing token |
| `@calendar: week` | The annotation of a main | A row with 7 copies of a day, `days[]` | `Week`, a week that is swiped to the next one |
| `@calendar: months` | The annotation of a main | 12 copies of a month, in rows of the same length, with a minimum width with a sizing token | `Year`, the 12 months of a year |
| `@calendar: year` | The name of a board of a screen | A board that wraps the 12 copies of a `@calendar: month`; the layers before it are the header of a year, and the ones after it, its footer. A text with the year, as `2026`, is the year of the header | `MonthYears`, the months of every year in one vertical scroll |

The names of the days and of the months, the state of each day and the first day of the week are of
the caller, so the calendar has no language of its own:

```kotlin
val state: CalendarState =
    rememberCalendarState(
        startMonth = YearMonth(2020, 1), // the months that are swiped to, from here
        endMonth = YearMonth(2030, 12), // to here
        firstVisibleMonth = YearMonth(2026, 11),
        firstDayOfWeek = DayOfWeek.MONDAY,
    )

Month(
    weekday = { day -> weekdays[day.ordinal] }, // "M", "T", "W"...
    dayState = { date -> if (date in closed) DayState.Closed else DayState.Open },
    onDayClick = { date -> open(date) },
    isDayEnabled = { date -> date <= today },
    state = state,
)
```

- **Columns.** The days of the week and the days are in the same 7 columns, all of the same width,
  and each one is in the center of its own. A day is as big as in the design; with less width it is
  smaller, and it stays round. All of its column is clicked.
- **Weeks.** A month always has 6 weeks, the last ones without days, so it is as high as any other
  one: a dialog keeps its height from a month to the next one, and so do the months of a year.
- **Months in a row.** `MonthYears` and `Year` have as many columns as fit with the minimum width
  of the design, only 1, 2, 3, 4, 6 or 12, so every row is full. With less width there are fewer
  columns, never smaller months. For example, with a minimum of 320 and a gap of 16, a year has 3
  months in a row from 992, 2 from 656 and 1 under it.
- **Smaller months.** To draw more months in a row in a narrow window, the month and its day have a
  smaller variant, marked as `@scaled: size = compact`, with its own minimum width with a sizing
  token. The screens with copies of it, in a board of any width, have the fewest months in a row
  that aren't wider than the minimum of the design, and never narrower than the one of the smaller
  variant. A month narrower than the design is drawn smaller whole, with its days, letters, corners
  and frame: by the square root of its width, so half as wide has letters of 71 %. A larger font
  needs wider months, so there are fewer ones. For example, with minimums of 320 and 160 and a gap
  of 16, a row of 288 has 1 month, one of 358 has 2, or 1 with a font of 130 %, one of 704 has 3 and
  one of 1080 has 4. The other screens keep the months of the design: `minMonthWidth` of
  `MonthYears` is the minimum of the design without a value. One month alone works the same: a copy of
  the smaller variant passes its `minMonthWidth`, and the month is drawn smaller in a place narrower
  than the design, so its weekdays and its days keep their proportions.
- **Colors of a month.** A calendar whose card has a color of a folder with the 12 months, as
  `color.month.july.frame`, has the ones of the month that it shows. The 12
  folders, from `january` to `december`, have the same color tokens. `monthColors` changes them:

  ```kotlin
  Month(…, monthColors = { month -> if (month < current) past else SampleTheme.color.month.july })
  ```

  The copies in the screens have the tokens of the month that they draw, or they are a violation.
- **Weekend.** The names of two days in one board of `weekdays[]`, as a pill for Saturday and
  Sunday, are drawn together, also in a week that starts on Sunday, where each one is at an end.
- **Swipe and arrows.** The state scrolls the calendar, so the arrows of the design are its other
  way to change the month: `state.animateScrollToMonth(month.next)`. `state.firstVisibleMonth` is
  the month to write next to them.
- **Years.** `MonthYears` opens at the first visible year of its state and keeps its place. It
  scrolls by itself, so the screen of a board marked with `@calendar: year` doesn't, and its layers
  over it stay in their place. `isMonthVisible` hides the months before the first date of the app,
  and `state.startYear` can be moved back while it is scrolled. To open it with today under the
  middle of the screen:

  ```kotlin
  val state: YearCalendarState =
      rememberYearCalendarState(
          startYear = Year(2024),
          endYear = Year(today.year + 1),
          firstVisibleYear = Year(today.year),
      )
  var isPlaced: Boolean by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(state) {
      if (!isPlaced) {
          state.scrollToDate(today)
          state.scrollBy(-state.layoutInfo.viewportSize.height * 0.6f)
          isPlaced = true
      }
  }
  ```

- **Parents.** The calendars are lazy layouts, so their parents can't ask for their intrinsic
  sizes, as `Modifier.height(IntrinsicSize.Min)` does, and `MonthYears` can't be inside a
  vertical scroll.

### Screen references

With `screens {}`, the generated `penpotScreenSamples` have the `PenpotScreenBoard` of each width:
the size of its board in pixels at the scale of its width, and the heights of the status and
navigation bars that it draws, the copies marked with `@status-bar` and `@navigation-bar`.
`PenpotScreenReference(board) { … }` draws a sample as the image of its board, with those bars
covered with magenta, so a test compares it with the picture that `penpotSnapshots` makes of the
board, with the same bars covered. `testing { screens() }` does it for all of them (see
[Tests of the design](#tests-of-the-design)):

```kotlin
penpot {
    screens {
        files("00000000-0000-0000-0000-000000000001")
        references { scale(narrow = 2.0, wide = 1.0) } // the defaults
    }
}
```

The boards marked with `@under-construction` aren't in `boards`, only in `widths`, as their images
have what their screens don't draw yet. So they aren't compared, and they are when the mark leaves.

### Tests of the design

`testing {}` compares what Compose draws with the pictures of Penpot, in `check`:

```kotlin
penpot {
    testing {
        theme("com.example.design.TestTheme") // see below
        themes("Mode")                        // also its `Dark`, with the rest as in the default
        background("color.background")        // around the components in their pictures
        tokens()      // each typography, shadow, radius, border and color
        assets()      // each icon and image
        components()  // each state of each component
        screens()     // each board of the screens
        threshold(0.0002) // the part of the pixels that can differ: 0.02 %, the default
    }
}
```

- `penpotGenerateTests` writes a test for each picture, and a program that draws them, in a source
  set of its own, so your tests don't change them.
- `penpotSnapshots` paints the pictures of Penpot with `penpot-cli`, in `build/penpot/snapshots`.
- `penpotTest` draws the same pictures with Compose and compares them. It is in `check`. It writes a
  page, `build/reports/penpot/tests/index.html`, with the two pictures side by side and how much they
  differ, and fails if one is different:

  ```
  Penpot tests: 16 of 20 are as in Penpot. file:///…/build/reports/penpot/tests/index.html
  ```
- `--tests` draws only some: `./gradlew penpotTest --tests '*InputsTag*'` compiles nothing and draws
  those pictures. It is the same everywhere: Windows, Mac and Linux give the same pixels, as Compose
  for the web draws them in Node, with no browser, no graphics card and no Docker.
- A change in the design runs `penpotGenerate`, `penpotGenerateTests` and `penpotSnapshots` again,
  which paints all the pictures of Penpot again (about 2 minutes for a design of 2,300 pictures),
  and the program is compiled again only if its code changed. Without a change, `penpotTest` takes
  seconds.

The program is compiled for `wasmJs`. If the project has that target, the plugin adds a compilation
of its own to it, `penpotTest`, that sees `main`, and `assemble` and the publication don't have it.
The plugin never adds `wasmJs` to a project that doesn't have it.

#### Projects without `wasmJs`

The plugin adds a web target of its own, `penpotDesign`, out of the source sets of the project, only
for the tests. It isn't built nor published. As nothing of the project is for the web, it compiles
the generated code again, and **only one file of the project**: the one that declares
`testing { theme }`. That file can use the generated code and the Compose libraries that it uses, and nothing else of
the app nor other libraries. For example:

```kotlin
// src/commonMain/kotlin/TestTheme.kt
package com.example.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal fun TestTheme(mode: SampleMode = SampleMode.Light, content: @Composable () -> Unit) {
    SampleTheme(mode = mode) {
        Box(Modifier.fillMaxSize().background(SampleTheme.color.background)) { content() }
    }
}
```

```kotlin
penpot { testing { theme("com.example.design.TestTheme"); themes("Mode") } }
```

If that file uses something else, as a class of your app or another library, the compilation of
the tests fails with Kotlin's own error, `Unresolved reference 'Analytics'`, in that file. Nothing
else is added: move what the theme needs to another file that the theme calls, or add `wasmJs` to
the project. If `penpotDesign` ends up depending on `commonMain`, as with `dependsOn` in `all {}`,
`penpotTest` says so and what to do. A project that isn't Kotlin Multiplatform has no `penpotTest`.

### Skills for AI agents

Two plain [Agent Skills](https://agentskills.io), which people can read as guides too:

- [`skills/penpot-design`](skills/penpot-design/SKILL.md) has the rules to build a Penpot design that
  generates good code: the component is the source of truth, every value has a token, and what to
  check before a screen is finished. It has a guide for each topic: what a layer means, with Penpot
  Blueprint or with marks, and how to move from the marks to it; clicks and hover, navigation and
  motion, cards and rows, bars and scroll, overlays, and copies.
- [`skills/penpot-generator`](skills/penpot-generator/SKILL.md) has the rules to change this plugin and
  to review what it generates, with the faults that it has already had.

Copy or link both folders, next to each other, where your agent reads its skills, as
`.claude/skills/` for Claude Code. The rules of your own project, as the language of the texts, go in
its `AGENTS.md`. [penpot-cli](https://github.com/JavierSegoviaCordoba/penpot-cli) and
[Penpot Blueprint](https://github.com/JavierSegoviaCordoba/penpot-blueprint) have their own skill. To
change this plugin, start in [AGENTS.md](AGENTS.md).
