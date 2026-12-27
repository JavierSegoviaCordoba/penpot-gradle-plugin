# Hidden layers and optional pieces

A component is easy to read when what you see is what it is. Every hidden layer is one more thing that somebody has to know, that a copy can show by mistake, and that the generated code turns into a parameter.

Before adding a layer that starts hidden, find its row:

| You need | Right | Wrong |
|---|---|---|
| A piece that is there in some copies: the button of a notice, the second line of a row | One hidden layer, named as what it is (`action`, `detail`). Penpot has no other way to say "optional" | A second component that is equal but for that piece |
| The same text or icon in another colour or style: an amount that is paid, due or struck out | **One** layer, and a variant with the state (`amount=paid`) that gives it its token | Three layers for one amount (`amount`, `amount paid`, `amount due`), two of them hidden |
| More rows of a list | The list draws two or three rows, and says that it is a `list` in Blueprint (or its name ends in `[]`); a screen adds the ones it shows, in a board that is a `list` too: if it is not, the app gets exactly the rows drawn. So if its rows are always the same ones, as in a settings page, the board of the screen is not a `list` (or it is `rows[] @string`) | Rows 4 to 24, hidden, in the component |
| Another use of the row: with a checkbox, with a picture, with a table of figures | Another component, or a variant, with only its own pieces | One row that has all the pieces of all the uses, nearly all of them hidden |
| To keep something "for later" | Delete it. The saved version has it | A hidden layer |

## Rules

1. A layer that is hidden in every variant, and that no copy shows, is deleted.
2. Two layers for the same data, of which only one is seen at a time, are one layer with a state.
3. A component has a few optional pieces, about five. When it needs more, it is several components: split it by what it is used for, not by how it looks.
4. A piece used by one kind of copy only is not in the component of all of them.
5. An optional piece that is hidden leaves no gap: it is inside the flow, never placed by hand.
6. In a copy inside a component, do not take off by hand what the piece has, as its shadow. If it goes without it there, that is a variant of the piece. The plugin draws the piece as it is.
7. Before deleting a hidden layer, list the copies that show it, in all the files, and give each of them its new place first.

## Check

For each component, with its copies of all the files:

- layers hidden in every variant that no copy shows: must be 0;
- layers that are never seen at the same time and have the same data: must be 0;
- optional pieces of one component: more than five is a question for the owner;
- numbered hidden rows (`row 4`, `row 5`...): must be 0.

*Example: the row of a list had 25 pieces that none of its own variants showed: a checkbox, a badge, a link, three amounts. Nobody could tell which ones a screen used, and each new variant repeated them all. As a person row, a payment row and a choice row, each one has three or four.*
