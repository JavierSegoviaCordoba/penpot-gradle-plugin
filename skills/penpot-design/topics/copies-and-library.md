# Copies, variants and library updates

1. A swapped icon does not take the colour, the line width, the size nor the name of its place: set those tokens and the name, those that the place gives. Its drawing has another id after the swap.
2. Penpot can drop the token of a size after a theme change or a library update. Count the tokens before and after.
3. Penpot can change by itself, when a page is opened or changed, the component of a copy inside a component. Accept it only if the main has that same component there, and nothing else changed.
4. `resetOverrides()` puts back the whole copy, with its texts. Save the content first, reset, put the content back and compare.
5. The plugin reads the library **as it is being edited**, not the published one. Before a download, the one who edits leaves it whole: no half variants, no trial pieces, no removed property still in use.
6. Library and screens are downloaded together, in the same moment.
7. A copy inside a component never carries a text style of its own. Penpot puts back the one of the component by itself, at the next theme change or update, and the text changes size without anyone touching it. If a place needs another style, make a variant of the piece.
8. Swapping a piece loses more than its text: also the alignment, what was hidden and the size that its place gave it. The spaces of the new variant may not arrive either: the copy can keep those of the old one. Compare all of that before and after each swap.
9. In a component without automatic layout, a piece inside a copy keeps the place it was given by hand. When its component changes size, look at that place again: a picture can end over the text next to it.
10. The size stored in a text must be the one that its style token gives. When both differ it looks right until something is laid out again.
11. In a component with variants, no variant lies on top of another one. The one below is never seen, and nobody notices that it is wrong.
12. When you change the variant of a piece (or swap it) and the component around it had already swapped the pieces inside that piece, Penpot **turns round their order** and keeps their texts: two options change places. A second change puts them right again. After any change of variant compare the order, not only the names.
13. The same change gives the piece the fixed width of the new variant instead of the width of its place, and a neighbour that fills can end with size 0. Put back the width of the place, its token and its fit to the content.
14. Before resetting many copies, list the ones that have a swapped piece or another variant inside: they are the ones that can break. Reset copy by copy, compare at once with before (texts, pieces, order, sizes, fill or fit), and if one is not equal go back to the saved version and leave that copy out. Never leave a broken copy saved and never mend it layer by layer.
15. A drawing inside a copy that was resized can stay where it was, or with its old size, while its box is right: an icon a little outside its circle, a photo of 64 in a frame of 48. After resizing or changing a variant, compare the box of the layer with the drawing inside it, not only the box.
16. Do not take off by hand the shadow of a picture in a copy. Use the variant without it.
17. After saving a change in a component, generate it and compare its picture at once, before the next change. A save without faults in the file is not proof that the component is still generated.
18. If a script stops, first look at what is saved at that moment and say it. A stop is not the same as nothing written.
19. A component that has copies of others inside must take their changes too. A copy inside a main that is behind its component gives the old look to every screen that uses it. After changing a small piece, look at the mains that have it inside.
20. Renaming a layer breaks what names it: the rules of `penpot-cli` (`PENPOT_CLI_RULES`), the scripts and the code. Look for the old name in all of them before, and count the screens and the components that are generated before and after.
21. A copy placed inside a component comes with its sample words. Write the right ones in that component at once, or every screen that takes it shows the sample: a back link that says "Orders" in the steps of a sign-up.

## Check

Run it on the library before publishing, and on a screen file after it takes the library. For each copied layer, find the layer it comes from and list:

- the text style token is different: must be 0;
- a padding, gap or margin is different and the copy does not have it marked as its own change: must be 0;
- the stored text size is not the one of its token: must be 0;
- two variants of the same component that overlap: must be 0.

After each swap or change of variant of a piece, compare its text, alignment, visibility, **order**, size and spaces with the version saved before. After a reset of many copies: copies whose content is not equal must be 0, and visible layers of size 0 must be 0.

*Example: a list row had the initials of a person in a smaller style, written in the copy. In light it looked right. After changing to dark and back, the initials were bigger and touched the edge of the circle. With a small variant of the initials, nothing changed.*
