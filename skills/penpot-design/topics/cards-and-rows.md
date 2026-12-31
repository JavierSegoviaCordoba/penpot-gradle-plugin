# Cards, rows and lists

1. **A card has one background and ends round.** No row inside it has the colour of the page: it hides the round corners, and the card seems cut.
2. The total of a list is one more row of its card, with a separator above it, or it is outside the card with a gap. Never in between.
3. A separator goes **between** two rows. None after the last one.
4. Rows of the same list have the same height, the same padding, and their amounts in one column, aligned at the end.
5. The first and the last row leave the same space to the edge of the card.
6. The columns of a table have the same width in the header and in every row, and the header is aligned as its cells.
7. A marked row (a coin, a status, a person) is a variant of its piece. When a copy of another size is swapped in, look at it in the generated screen too: its size must arrive.

8. The title of a card and the line that explains it go in a board of their own, with their small gap. Loose in the card, they get the gap of its rows, and the line looks like it belongs to what is below.

*Example: the row "Total" had the background of the page inside a white card. In the sketch nobody noticed. In the app the card ended in two square corners with a loose line.*

## Check

Run it on the components and on every screen: take each visible frame with a fill, find the nearest frame above it that also has a fill, and list the ones whose fill is another colour, that are at least 80 % as wide and that touch its bottom edge. A bar at the bottom of a window may be in the list. A row of a card may not.

A row that is drawn in the screen, and not in a component, has to be mended in every screen that has it, so search in all the files before you say that it is done.

## A picture that glows

1. The glow of a picture is **one native drop shadow** on the picture. Never a second copy of it, blurred, behind: it doubles the layers, and the frame around it cuts the blur with a hard edge.
2. The layer of the picture says what the app draws, with `effects` in Blueprint:
   - `{"glow":"reflection"}`: the same picture blurred behind it, each area with its own colour;
   - `{"glow":"color"}`: one colour, the main one of the picture.

   `penpot-cli blueprint set "Shop/Library" "Cover > photo" effects '{"glow":"reflection"}'`.
3. The shadow has the main colour of the stand-in picture. So a normal shadow (neutral) and one that comes from a picture can be told apart at a glance. The colour is only a hint: the app takes it from the real picture. It is the one plain colour allowed without a token, and only there. Offset, blur and opacity are those of tokens that exist.
4. If the stand-in pictures are components, the shadow lives **inside each one**, and the size of the shadow goes with the shape of the picture (square for thumbs, tall for covers). Then swapping the picture brings the colour of the new one, and nobody sets it by hand in a copy.
5. Penpot paints no shadow for a frame without a fill. Give the picture's frame a plain fill of the same colour, behind the art.
6. The frame around the picture must not cut. The round corners go on the picture itself.
7. A shape that is only used without glow gets no shadow. Where a picture without glow uses a shape that has one, a frame of the size of the picture cuts it.
8. The picture **stretches with its frame**: constraints left & right and top & bottom. Pinned at one corner it keeps its size, and in a frame of another size it covers the text beside it, or the plugin refuses the component.
9. In a test the app paints the glow with the colour of the design, to compare it. The real app takes it from the picture.
10. After changing a stand-in picture, look at its copies: the art inside can come out squashed or at its natural size, while the frame has the right size.

*Example: the cover of a trip had a blurred copy of its photo below. In the design it ended in a straight line, 16 px under the photo, on every card, and nobody had seen it because each check looked only at sizes and tokens.*

### Check

- No blurred layer repeats a picture: search for layers with blur whose content is the same component as a picture beside them. It must give 0.
- For each layer with a glow: no frame above it that cuts ends before the shadow does (the size of the picture plus its blur, moved by its offset), and it has exactly one shadow.
- For each use of a shape with shadow: it says its glow, or it has a frame that cuts at its size.
- For each copy of a stand-in picture: the layers of the art keep the proportions of the original, and the art covers the whole frame.
- Look at one piece at 300 %, on a light and on a dark background, and swap its picture once.
