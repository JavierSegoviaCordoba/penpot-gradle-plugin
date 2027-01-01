# Clicks and hover

Read it before putting a link or saying what a click does, and before reviewing a generated screen.

## In the design

1. **The link goes on the smallest thing that is pressed**: the button, the chip, the row. Never on a component that has buttons inside.
2. **Never two clickable layers one inside the other**, unless the inner one is a real button of a row that is clicked whole (a row with a "..." button). Then each has its own link.
3. A row that is clicked has its own padding, or lives in a card with padding, so that its hover has room at both sides of the content.
4. Something that is disabled uses the disabled variant. Do not lower the opacity by hand in the copy.
5. Everything pressed is at least 48 x 48 to touch, also when it is drawn smaller. The layout does not move to get it.
   A component that is clicked and has no background, as a link, a "Back" or a checkbox with its text, has that box itself: a height of 48 by a token, the same padding at both sides, its content centred, and it hugs its width. Its hover is exactly that box, so all of them are equally high. Around it, give the margin that lines its text up with the rest: 12 less for it, not 12 more for its text.
6. **What may be clicked, or not, is a variant.** If one row is clicked and another one is not, the component has both variants: the one that is clicked has a `click` in Blueprint, and gets the hover, the pointer and the focus; the other one says nothing, and has none of them. Do not use a clicked row where nothing is clicked, nor hide the difference by hand in the copy. A copy of the variant that is not clicked needs no link; with one, it is a fault.
7. Every click that is drawn says where it goes: a link of the prototype, or the `click` of Blueprint, as in [Navigation and motion](navigation-and-motion.md). A clickable without answer is a fault, not a doubt.
8. **What has no words says what it is.** An arrow, a bell or a "..." gets a name for screen readers: what it does, as `Previous day`, not what it looks like, as `Arrow`. Say it once in the component, with `accessibleName` in Blueprint, and in the copy when it is only of that place: `penpot-cli blueprint set "Shop/App" "Calendar > previous" accessibleName "Previous day"`. Without it, it is the name of the layer, so name the layer after what it does; and if that says nothing, as `action`, the last part of the name of the screen that its link opens.

*Example: `Orders / row` has the variants `mode=link`, with a `click`, and `mode=plain`, without it. The list of a closed order uses `plain`: no hover and no pointer, and the code passes `null` as its callback.*

*Example: a date bar has "previous", the date and "next". The link to the calendar was on the whole bar. The hover covered the three buttons and the screen around them. Right: the link is on the button with the date.*

## What a right hover looks like

| Rule | Wrong when |
|---|---|
| Air between the hover and its content, at both sides | It starts at the icon or ends at the last letter |
| Rounded corners, whole | A parent or the corner of a card cuts it |
| Inside its card, with the same gap on every side, also in the first and last row | It touches the edge of the card |
| As big as its layer plus that small air | It covers a neighbour |
| Inside a container with its own shape (the − and + of a stepper, an icon in a field) it is smaller than the container, with a gap of about 4 all round. The area to touch is still 48 | It fills the container from edge to edge, or covers the number beside it |
| A circle only for one icon or a small square layer | A wide layer gets a circle as wide as itself |
| An option (a tab, a chip, a day) has the shape of its chosen state | It is chosen as a pill and hovers as a rectangle |
| A filled button keeps its colour and rises with a shadow | It changes colour |
| It fades in and out, even if very fast | It appears at once |
| Only one at a time: the inner layer wins | A button and the bar around it light up together |
| It does not cross separators | The line is seen through it |
| Rounded also over something square, as a cell or a small picture | It is a square with four corners |

The same holds for the press and for the focus of the keyboard.

**Another color under the pointer** is drawn, as a `hover` variant beside the `default` one, only for the variants that change, and only in the fill of their board.

**Room in a scroll.** A link or an icon without a background, first or last in what scrolls under a header or over a fixed bar, needs that room inside the board that scrolls: 8 for a link, or a background. `penpotCheck` says it, with the pixels that are missing.

**The fade is not said.** Every clickable has it by default, with the same times, whether the click comes from its component or from a link of the prototype. Do not write anything in the design to get it.

## Check

Go over **every** clickable of the screen with the pointer, narrow and wide, light and dark. A picture of the screen at rest never shows these faults.
