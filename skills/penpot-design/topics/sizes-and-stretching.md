# Sizes and stretching

The plugin does not guess a size. With a number that has no meaning it refuses the component, so that nobody finds the fault later in the app.

| The size is | In Penpot | In the app |
|---|---|---|
| The one of its content | Hug | As big as its content, in every language |
| What its place leaves | Fill, or constraints at both edges in a board without layout | Fills |
| A size of the system (a button, a thumb) | Fixed, **with its sizing token** | That token |
| A number | Refused: "height 40 is fixed: make it hug or apply a sizing token" | Nothing |

1. The height of a component is hug nearly always: its padding and its text give it.
2. **Writing a width or a height by hand, also from a script, can turn hug into fixed in the other direction too.** After it, look at both and put hug back.
3. What is inside a component that is used at several sizes stretches with it. If only one size is right, it has its token, and each other size is a variant.
4. Sizes and places are whole numbers. A half unit is painted blurred, and each program rounds it to a different side.
5. The board of an icon or a drawing has room for all its strokes.
6. A maximum width is the width that is drawn. If the design shows the piece narrower than its maximum, nobody knows which of the two is right.

*Example: a script changed the width of a switch from 380 to 382. It looked the same, but its height was not hug any more, and the plugin refused it: every screen with that switch lost it.*

## Check

- fixed widths and heights without a token, in components: must be 0;
- layers whose size or place is not whole, in components: each one with a known cause;
- each component placed once in a frame of another size: nothing sticks out, nothing is cut.
