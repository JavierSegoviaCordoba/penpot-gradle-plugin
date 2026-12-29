# Pictures and themes

1. Changing the theme **writes in the file**: it can drop tokens of margins and sizes, move layers and put styles back. Never change it and simply change it back. Save a version, change the theme, take the pictures, restore the version, and compare every layer with the state before: places, sizes and tokens that differ, 0.
2. Only one theme change in each session, with all the pictures of that theme taken together.
3. The renderer may paint only a part of a board and leave the rest empty, without any error: the picture keeps its full size. It was seen in a page that had been open for a long time. Open the file again and take the picture again; do not trust the ones taken before without looking at them.
4. Compare a picture with the board it comes from, never only with another picture taken in the same session: both can be cut at the same place.
5. A pale or empty zone in a picture is not proof of a fault, nor of its absence. Look in the file if the layer is there, visible and with its colour, and look at the component alone, before calling it a fault of the design or of the renderer.
6. Look at each picture at a size where the texts can be read. A sheet with everything very small is not "looked at".
7. The glow of a picture is **one drop shadow in the layer of the picture** and its `effects` in Blueprint: `glow` as `reflection` (the same picture blurred) or `color` (its main colour). Never a second blurred copy behind: when the picture of a copy is changed, the one behind stays as it was.
8. That shadow has a plain colour of the sample picture, without a token. It is the only shadow without one: a coloured shadow is seen at once as "this comes from the picture".
9. The board around the picture does not clip its content, or the glow is cut. The corner radius is in the layer of the picture.
10. After importing an SVG, look for shapes without a fill. One with only an opacity, as `fill-opacity=".18"`, is black in the SVG, and Penpot keeps the opacity but paints it opaque. Give it its fill: black at 18 %.
11. The board of a drawing has room for its strokes, in whole units. A line of 2 over the edge of its box is cut in half.
12. **Penpot does not change the thickness of the lines of a drawing when its copy has another size.** A house with lines of 8 in a thumb ten times smaller still has lines of 8. Give them the thickness in proportion, in each copy of another size. Better: draw with shapes with a fill, without strokes nor dashes, whatever will be used at several sizes.
13. The exception is a line that is exactly horizontal or vertical: Penpot already paints that one thinner. Leave its thickness as in its drawing, or it is made thinner twice.
14. A stroke may have a thickness for each side (top, right, bottom, left), and those win over the general one. A script that changes the thickness removes them, reads the layer again and fails if it did not change.
15. A picture that a component uses keeps its own corners and its own glow only if they are set in the layer of the picture. The shadow of a variant is the one that its uses have: if all of them change it to the same value, that value belongs in the component.
16. In a drawing with colours of the theme, every shape has its token: look at it in dark too.
17. Nothing with a glow lives in a board that clips its content, at any level above it.
18. A layer that is covered whole by another one has no fill. It is seen as a thin line of its colour around the corners.
19. A photo keeps its proportions: if its frame has others, it is cut, never stretched.
20. The look of the pictures of a design, as round corners and glow, is set once in the components that show pictures, in each variant and size. Look at each picture
    of the screens for it: a component without its corners gives square ones everywhere, and no check says it.

*Example: a card had the photo and a blurred copy behind. In forty copies only the front one was changed, and the glow of Rome was the one of Beijing.*

## Check

For each picture, find the last column and the last row that are painted:

- the same end in several pictures of different size means that the renderer cuts them;
- an empty end where the board has a visible layer means that the picture is not whole.

*Example: 40 dark pictures were declared whole because they were equal in size to the light ones. All of them ended at the same column: the renderer had cut them, and nobody had seen the right side of any table.*

## Under the pointer

Say it on the picture, `effects.hover`: `shine`, `zoom`. When the whole card has to wake its picture, give the card a `state=hover` variant; without one only the picture does.

A picture that rises or grows under the pointer is drawn so in that variant, only higher or taller: as an **absolute** layer, or moved where its board has no layout. No negative margins, and it keeps its width and left side.
