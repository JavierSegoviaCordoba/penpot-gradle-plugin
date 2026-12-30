# Comparing with the app

The proof that a design works is its picture from Penpot and the one of the generated app, compared pixel by pixel (`penpotTest` does it). Reading the values is not enough: a colour, a margin and a size can be right and the result wrong.

## Order

From the base to the top. A fault of a token is seen in hundreds of screens; mended first, they are mended all at once.

1. **Tokens**: a sheet for each text style with a fixed text, and sheets with the colours, corners, borders and shadows applied to a shape. Each `on` colour is seen as a text over its pair.
2. **Pictures**: each icon and each drawing alone, with space around.
3. **Components**: every variant and every state, alone, with space around so that shadows are whole.
4. **Screens**: they do not repeat the states of their components.

Do not go up a step while there is something red below.

## Rules

1. Nothing asks for boxes: no `strict(false)` in `components {}` nor `screens {}`, and no `penpot.boxes` property. With them, a component that is not generated leaves a dashed box with its name and the build goes on.
2. A difference is mended, not allowed. The limit does not go up to make one pass: 0.02 % of the pixels. A pixel is the same one up to half a pixel to a side; a text a whole pixel away is a difference.
3. A red mark in the picture of differences is not always a fault: it also marks a pixel that changes one level of 255, as in a gradient. What counts is whether the test fails.
4. Both pictures have the same scale, the same fonts and the same place in whole pixels. Letters are painted in a different way by each operating system: compare with the one that paints as Penpot.
5. When it fails, first look at which one is wrong. Penpot is wrong too: a drawing without a fill, a photo that is bigger than its frame.
6. Penpot cuts round corners without smoothing them, and paints the shadow of a cut picture with what is outside the cut too. The picture that is exported for the comparison smooths them; the design does not change for it.
7. The report says the cause of each difference: the layer, and if it is moved, wider, missing or of another colour. Start there, and group what fails by cause: one cause is mended once, for all the pictures that have it.

8. Before looking for a fault of colour in a whole picture, look if it is moved by one pixel. A layer that is not at a whole unit moves everything inside it, and all of it looks wrong.

## What Penpot and an app do differently

The plugin already takes care of these. They are here so that nobody "mends" them in the design:

- the place of the letters inside their line, up to one unit;
- the width of a text that is as wide as its letters: Penpot leaves one unit more;
- the thickness of the line of a struck or underlined text;
- shapes without a fill inside a group, which take the one of the group;
- the thin line of the background that is seen between a fill and its border;
- the length of the dashes of a line: its thickness plus 10;
- the letters of a line that is taller than its text;
- the border of a picture, which belongs to its place and not to the photo;
- a hover that reaches over its neighbour, and a shadow at the edge of something that scrolls.
