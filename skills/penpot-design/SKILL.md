---
name: penpot-design
description: Rules for creating, changing, reviewing or generating code from any Penpot design (screens, components, tokens, libraries) used with the Penpot Gradle Plugin. Read it before the first change in a Penpot file, before writing a script that writes in Penpot, before briefing an agent that will touch Penpot, before saying what its layers mean (texts, clicks, screens, lists, fields) with Penpot Blueprint, and before saying that a component, screen or file is finished. Also when a generated screen does not look like its design.
---

# Working on Penpot designs

The design is the source of the code: the plugin reads it and generates Compose. What looks right in Penpot but is built wrong comes out wrong in the app. So how it is built counts as much as how it looks.

The **owner** below is the person who decides on the design. An agent is never the owner.

With [Penpot Blueprint](https://github.com/JavierSegoviaCordoba/penpot-blueprint), what a design means is said in its data, never in names nor annotations: see [Saying what a layer means](topics/saying-what-it-means.md).

The rules of one project (language of the texts, sample data, who the owner is) are in its own `AGENTS.md`, and they add to these.

## The five rules that are never broken

1. **The component is the source of truth.** Nothing is fixed by hand in a copy.
2. **Every value uses a token.** No raw numbers or colours, anywhere.
3. **No new token without the owner's yes**, for that very token. Not even one.
4. **No existing token changes its value without the owner's yes.**
5. **Nothing is "finished" without looking at the picture and passing the plugin's own check.**

If a rule stops you, stop and ask. A workaround is never the answer.

## Read the guide of what you are doing

This page has the rules of always. Before touching one of these things, read its guide too:

| You are going to touch | Read |
|---|---|
| What a layer means: texts and translations, clicks, lists, fields, screens | [Saying what a layer means](topics/saying-what-it-means.md) |
| Links, buttons, anything that is pressed, hovers | [Clicks and hover](topics/clicks-and-hover.md) |
| Links between screens, animations | [Navigation and motion](topics/navigation-and-motion.md) |
| Cards, rows, totals, tables, pictures with glow | [Cards, rows and lists](topics/cards-and-rows.md) |
| Bars at the bottom, tabs, strips of chips, scroll | [Bars, tabs and scroll](topics/bars-tabs-and-scroll.md) |
| Dialogs, sheets, floating menus | [Dialogs, sheets and floating menus](topics/overlays-and-menus.md) |
| A new component or variant, optional pieces, anything that starts hidden | [Hidden layers and optional pieces](topics/hidden-layers-and-optional-pieces.md) |
| Copies, variants, swapped icons, library updates, downloads | [Copies and library](topics/copies-and-library.md) |
| Pictures of a design, light and dark, imported drawings | [Pictures and themes](topics/pictures-and-themes.md) |
| Any text, amounts of money, other languages | [Texts and the room that they have](topics/texts-and-room.md) |
| The size of a board or of what is inside it, widths and heights | [Sizes and stretching](topics/sizes-and-stretching.md) |
| Saying that a design and its app are equal | [Comparing with the app](topics/comparing-with-the-app.md) |

If you change the plugin itself, or review what it generates, read the skill [`penpot-generator`](../penpot-generator/SKILL.md).

## Every fault leaves a rule

When someone finds a fault that these guides did not prevent, the work is not finished until the rule is written:

1. Mend it at its source.
2. Write the rule in the guide of its topic, in one or two lines, as an order ("the link goes on the button"), with an invented example if it helps. Correct the rule that exists before adding another one.
3. Add how to see it: the check that would have found it.
4. A topic without a guide gets one, and its row in the table above.

## Everything that is seen is a component

A piece with its own background, border or rounded corners is a component **by default**, also the first time that it is drawn. A screen only places components: its own boards give rows, columns and space, and paint nothing but the background of the page.

Before drawing a piece in a screen, in this order:

1. **Look for it in the library**, by what it does and not only by its name: a list, a card, a notice. If it is there, use it.
2. **It is there and lacks something**: add a variant or an optional piece. Do not draw another one beside it.
3. **It is not there**: make the component first, then place its copy. "It is only used here" is not a reason: the next screen will want it.

What goes in it changes, as the rows of a list or the total under them: that is a list or an optional piece of the component, not a reason to draw it loose. Pieces already loose are not swapped one by one: group the equal ones, show the owner the list of components that come out, and change them all in one job.

The generator checks it: each piece drawn by hand is a fault that says which component it is, if there is one. Nothing allows one.

*Example: every row was a component, but the white card around the rows was drawn by hand in each screen. There were hundreds, all with the same background and corners. One change of the corner meant touching every screen.*

## Components and copies

A copy may set only:
- its content: texts, picture, swapped icon, chosen variant;
- the width or fill that its place on the screen gives it;
- what it means, when it is not what its component says: `penpot-cli blueprint set`.

A copy never sets: height, padding, gap, alignment, hug or fixed height, text style, colour, border, radius, or hidden layers that the component does not offer as a choice.

When a copy looks wrong, ask why the component is not right:

| What you see | What you do |
|---|---|
| Nearly all the copies need the same change | Change the component |
| A clear group needs it | Use a variant that exists; if there is none, make one |
| One or two loose copies | Put them back to the component |

- After changing a component, the copies must **inherit** the property again. Writing the same value by hand in the copy is the same mistake: the next change will not reach it.
- **Scripts are not an exception.** A script that writes layout or style values in copies is wrong, also when it "puts back" values lost in a library update. Values that must be put back were never in the component: move them there.
- Before finishing a component, count which properties its copies change by hand. The right number is 0.
- What is hidden counts. One layer for each thing: another colour or state is a variant, not another hidden layer. A component with more than about five optional pieces is several components.
- Build with fill, hug, ratio and padding. No negative margins, no spacer layers, no fixed size to push something into place.
- When a piece is taken out of a padded column, for example a strip that has to reach the edges, the rest must keep its width in every step. Penpot measures the texts in between: one moment with a narrower width wraps them and leaves the rows too high. Compare the height of each row before and after.
- Penpot can keep an old height until something in the screen changes, and then correct many at once. When you compare before and after, accept a new height only if it is exactly the sum of its layers (padding, gaps and layers). Anything else is a fault: restore the version and look for the cause.

*Example: a figures card had its texts centred in the component, and hundreds of copies moved them to the top by hand. Penpot looked right; the app painted them centred.*

## Tokens

1. First look for a way without a number: fill, hug, ratio, padding.
2. If a number is needed, round to the nearest existing token **of the same family**, also when it is more than 10 px away. The height of a top bar is not the height of a calendar day: same number, wrong family.
3. Keep the sizes of a scale regular, as only even numbers. Line heights are free.
4. If nothing fits, ask the owner with a picture: name, value, where it is used, how many screens, and the existing token it would round to. Wait for the answer.
5. The decoration of a text style is written as Penpot's tokens want it: `strike-through` or `underline`. With `line-through` the token has no value and the text loses its whole style, without a warning.
6. A text with some words in bold is **one text**, not one layer for each word. The words have the tokens of the size and of the family, and the weight by hand: a typography token writes the weight again when the theme changes, and the bold is lost. There must be a text style with those same values, so that the plugin finds it.
7. Keep a closed list of allowed names. Nothing is published with a name that is not on it.
8. A token can always be swapped for another later, so a doubtful space does not stop the work: write it down and go on.

Watch out: Penpot can drop the token of a size when the drawn size differs a little (an icon of 19.99), when the theme changes, when a library update is accepted, or when its board is laid out again or combined in variants. Read the tokens again after each of those, and at the end of a list of operations: `do` of `penpot-cli` does it by itself.

## Order of work

1. Tokens first. Then components, seen in a picture, filled with real content, beside the approved design. Then screens. Do not start one before the one above is right.
2. A fault that can be in more than one screen is fixed at its source (component, then shared script), never screen by screen.
3. Save a version with a name before writing, `penpot-cli save "Shop/App" "before the new card"`, and before a big change always. Do not duplicate a file to try something.
4. One writer at a time. Close the components first, then finish one file for good (update, checks, pictures, generated code) before the next one starts. Several files at once look faster, but each late change of a component is paid again in all of them.
5. Before renaming a layer, look for who names it: rules, scripts, the code. A rule for the columns of `cells[]` does nothing for `cells`, and the next update makes them all equal.
6. A script goes to a second file only after it has done the first one without surprises.
7. Join the component changes and publish the library once. Take the pictures after the last change.
8. Accept the library update in every file that uses it before working on that file again.

## The design goes first

- A screen, a dialog, an entry of a menu or a text is drawn before there is any code of it, also when the code would be faster. Then it is generated, and the app only gives it data.
- When the app already has something by hand, draw it as the app has it today, generate it, and delete what was by hand. A board that is older than the app is put up to date, not copied as it is.
- Look for the boards that exist before drawing: a page of settings can have one that nobody uses.
- Draw several screens that go together and generate once: a generation costs minutes, and a picture of a board costs seconds.

*Example: a page of settings was written by hand "to try it sooner". The owner found out by asking where it was in the design, and it had to be done twice.*

## Asking the owner

A choice about how something looks is asked with pictures: the whole screen, today beside the proposal, the widest size that is used first. A new piece is shown
in every place where it lives, as before and after logging in. A crop, a piece on its own or words alone are not enough to choose.

## What counts as a painting fault

Stops a screen: not aligned (columns, left edges, amounts, an icon with its text, unequal gaps between equal rows), moved, cut, overlapping, sticking out, stretched, missing, wrong colour or component, clipped text (texts wrap or end in an ellipsis, and an amount of money gets smaller or takes another line).

Does not stop it: a space that is even and tidy but could be a bigger or smaller token. Write it in a list for later.

The approved design wins over the component and over your taste. Never change how a design looks to make the generation pass.

## Before saying "finished"

Do all of it, and give the numbers:

- [ ] `penpotCheck` passes, and no build asks for boxes. Values without a token: **0**.
- [ ] Tokens that are not on the allowed list: **0**.
- [ ] Loose pieces with a background, border or corners in the screens: **0**, or each one with its reason. Compare them by what they have inside: two equal ones are a component that is missing.
- [ ] Style or layout changed by hand in copies: **0**.
- [ ] Hidden layers that no variant nor copy shows: **0**. Hidden twins of a layer in another colour: **0**.
- [ ] Before and after of every layer: each move has a known cause, colours of icons included.
- [ ] Looked at by eye, light and dark, narrow and wide, beside the approved design.
- [ ] The **generated screen compared with the Penpot picture**. This finds faults that no other check sees.
- [ ] `penpot-cli fixes --from blueprint`: **0**, or each one with its reason.
- [ ] The generated code compared with the one of before: each file that changed has a known cause.
- [ ] Links go to the right screen.
- [ ] Nothing that the app shows is without its board: look for the screens and dialogs written by hand in its code.
- [ ] The generated app **used, not only looked at**: the pointer over every clickable, every tab, one detail and back, every dialog, sheet and menu, scrolled to the end.
- [ ] Each fault found on the way has its rule in the guide of its topic.
- [ ] Each kind of thing mended by hand was looked at: automatic, to ask, a tool to mend, or a decision.

"Drawn", "looked at" and "finished" are three different words. Work that will be redone is not finished.

## A fault mended by hand is a fix that is missing, or a decision

Every time something is mended by hand in Penpot, or put back after a write, ask which one of these it is. Decide it by looking at the case, not by habit: most of what is done by hand is design, and must stay so.

| Is it | When | What to do |
|---|---|---|
| Automatic | There is one right answer that comes from the design itself, nothing that a person put is lost, and any team would want it | A rule in `fixes` of `penpot-cli`, that `penpotApply` writes, with its test |
| To ask | One answer is likely, but only because a value is equal or a layer looks like another one | A rule in `fixes` marked to ask: it is only written when a person names it |
| Better not to happen | A tool broke it, as a write that loses a link | Mend that tool, not what it left behind |
| A decision | It changes how something looks, what it says or where it goes | Never automatic. It is said, and a person decides |

- Automatic: a copy keeps a piece that its component made again, so it follows nothing; a drawing painted out of its box; a copy that lost the token of its component and still has the same value.
- Not automatic: centring a message, lining up two fields, where a click goes, taking out a checkbox, which one of three tokens with the same value.
- When in doubt it is not automatic. A wrong fix that writes by itself is worse than a fault that is said.
- At the end of a day of work, go through what was written in Penpot and answer this for each kind of change.

## Design or generator

- When something comes out wrong, say whose fault it is: the design or the plugin.
- Do not change the design to hide a fault of the plugin: open an issue with a small invented example.
- Do not silence the plugin to hide a fault of the design.

## Texts and data

- One language in the whole file: pages, boards, layers, texts and annotations.
- Invented data only (John Doe, example.com). Never real names, e-mails, ids or places.
- An annotation is free text for people. What the plugin has to know is said in Penpot Blueprint.

## Briefing an agent

Tell it to read this skill first, and repeat in the brief the five rules, its file, and who changes components. Ask for its numbers from the list above, not for "done".
