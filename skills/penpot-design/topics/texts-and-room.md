# Texts and the room that they have

The words of a design are only one case: another language is often 40 % longer, an amount has three more digits, and a person has a larger font. A text that is cut then is a **fault of the design**, not of the translation.

## Rules

1. **Every text says what happens when it does not fit**, and the plugin fails the build without it. In Blueprint it is `room`, in the text of the component, and its copies have the same:
   - `{"tooLong":"wrap"}`: all the lines that it needs. For paragraphs, messages and small letters.
   - `{"lines":1,"tooLong":"ellipsis"}`: titles and names, of one line or more.
   - `{"lines":1,"tooLong":"shrink","smallest":"type.numeric-xs"}`: amounts. Only in a component.
   - `{"lines":1,"tooLong":"icon"}`: the label of a button that has an icon. Only in a component, or in one of its copies.
2. **No text lives in a fixed box.** It fills its place and wraps, or it is one line that ends with an ellipsis. The height of its box comes from its lines.
3. **An amount of money is never cut**: it gets smaller, then takes another line, or it scrolls in its field. Never an ellipsis: `1,234,5…` is another number. In Blueprint: `room` as `{"lines":1,"tooLong":"shrink"}`, with the token of its smallest size.
4. In a row with a text and an amount, the text gives way: it fills the row, and the amount hugs.
5. A button, a tab or a chip is as wide as its words. Where they do not fit, the row wraps or scrolls.
6. A short phrase is better than a small letter. Look for fewer words before anything else.
7. A name inside a sentence (`Join Sample Agency`) makes the whole sentence data, or the sample name reaches the app. The app gives it in each language.
8. Use the typographic apostrophe (`I’ve`, not `I've`) in every file: two ways of writing it are two texts to translate, and a test that looks for one does not find the other.

*Example: a card of a bank said `+2,345.6…` on a phone. Its amount was one line with an ellipsis, as every other text of the card, and in the design it fitted.*

## How to see it

- Write in each text of the component 40 % more letters, and in each amount `-1,234,567.89 €`, at the narrowest width: nothing is cut, covered or out of its board.
- `penpot-cli fixes "Shop/App" --from blueprint` lists the texts without `room`, and `fix` writes the one that the box of each text gives, so nothing looks different. Read the list after it: a box says what the text does today, not what it should do.
- With translations, `penpot-cli picture "Shop/App" "Home [narrow]" --language es` draws the board with the words of that language, and says which texts do not fit.
