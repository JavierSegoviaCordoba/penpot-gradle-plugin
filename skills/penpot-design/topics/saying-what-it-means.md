# Saying what a layer means

What a picture does not show (where a click goes, which texts are translated, what repeats) is said in the design with [Penpot Blueprint](https://github.com/JavierSegoviaCordoba/penpot-blueprint), a plugin of Penpot: it is data of each layer. **Everything is said there**, never in names nor in annotations, which are for people.

A person says it in the window of the plugin, in *This layer*. A program, with `penpot-cli blueprint`. How to add it, and how to use it well, is in the skill [`penpot-blueprint`](https://github.com/JavierSegoviaCordoba/penpot-blueprint/blob/main/skills/penpot-blueprint/SKILL.md).

## Which part says each thing

| To say | Part | With `penpot-cli blueprint …` |
|---|---|---|
| Where a click goes, or what it does | `click` | `click "Shop/App" "Checkout > Pay" --screen Payment` |
| What is clicked: a tab, a checkbox… | `click`, its `as` | `click "Shop/App" "Paid" --action "Shows the paid ones" --as tab` |
| A text is of the app, or it is fixed | `text` | `text "Shop/App" "Order > total" --data total` |
| Its data is a number, not words | `text` | `text "Shop/App" "Order > seats" --data seats --number` |
| Its translation | a string of the file | `translate "Shop/App" order.title es "Pedido"` |
| How many lines, and what if it is too long | `room` | `set "Shop/Library" "Card > title" room '{"lines":2,"tooLong":"ellipsis"}'` |
| What an arrow is, for a screen reader | `accessibleName` | `set "Shop/App" "Calendar > previous" accessibleName "Previous day"` |
| A field to choose from | `field` | `set "Shop/Library" "Select" field '{"type":"choice"}'`: its arrow, the last layer with a click, opens the list |
| A field, its focus and its error | `field` | `set "Shop/Library" "Input" field '{"type":"email","error":"message","errorVariant":"state = error"}'` |
| What the keyboard does | `keyboard` | `set "Shop/App" "Log in > password" keyboard '{"enter":"submit"}'` |
| Rows that the app puts | `list` | `set "Shop/App" "Orders > rows" list '{"name":"orders"}'` |
| Which variant is the selected or the disabled one | `variants` | `set "Shop/Library" "Checkbox" variants '{"selected":"checked = yes"}'` |
| Which property the app changes in the copies | `variants` | `set "Shop/Library" "Status" variants '{"chosenByApp":["kind"]}'` |
| What fills as a progress goes on | `progress` | `set "Shop/Library" "Progress > fill" progress width` |
| What scrolls to the side | `scroll` | `set "Shop/App" "Orders > filters" scroll horizontal` |
| The glow of a picture, what spins | `effects` | `set "Shop/Library" "Cover > photo" effects '{"glow":"reflection"}'` |
| What a board is, and its state | `screen` | `state "Shop/App" "Orders empty" Empty --of Orders` |
| A board is not a screen | `screen` | `set "Shop/App" "Icons" screen null` |
| Navigation, calendar, bars of the system, what code draws | `navigation`, `calendar`, `systemBar`, `custom` | `set "Shop/Library" "Sidebar" navigation true` |

A layer is named by its way, as in `penpot-cli find`. `--screen` takes the whole name of a board, or its id. Two boards with that name are told with their ids: any width of the screen is right.

The rest, and what each part does, are in the [README](https://github.com/JavierSegoviaCordoba/penpot-gradle-plugin#penpot-blueprint). The values are in [the format](https://github.com/JavierSegoviaCordoba/penpot-blueprint/blob/main/docs/format.md).

## Rules

1. Say it in the component. A copy only says what is different there.
2. A part is written whole. A copy that changes the type of its field says its error and its variants again.
3. A copy can add, and can take away a click (`click` as `null`). It cannot take away the other things of its component, as its Enter key: that is a variant, or another component.
4. **A board that is not a screen says it**: a sheet of icons, a page of notes. The generator skips it, whatever its name is, and a click that goes to it is a fault.
5. **A link of the prototype already decides a click**, if it goes to a screen or back. Do not say it again: it is a second thing to keep right.
6. A field says the type of what is written in it: `email`, `phone`, `number`, `amount`, `date`… The phone shows its keyboard, and a `number`, an `amount` or a `phone` takes nothing else, typed or pasted: a code with letters is a `text`. If a component is used for several, each copy says its own.
7. A key is only needed to translate the text in Blueprint. Without one, the generator makes it. One word that is two in another language, as `Open` for a button and for a state, needs one key for each.
8. Example data is translated too, or the screens are seen half in English: a string `example.<words>` with the same words is enough, and the text stays as data.
9. No name says a state: a variant called `selected` or `disabled` is only a drawing until `variants` says it. Digits are words until `number` says it.
10. What Blueprint says is not repeated in a name. A layer is named as what it is: `rows`, `photo`, `pay`.

## Check

- `penpot-cli fixes "Shop/App" --from blueprint`: 0, or each one with its reason. `penpot-cli fix "Shop/App" --from blueprint` writes the ones with one right answer.
- `penpotCheck`: it fails with data that cannot be read, and says what the code does not do yet.

## The cells of a code

Draw them as copies of one component with the states `active`, `empty` and `filled`, and `selected` for a written cell that is chosen: without it, a written character can only be deleted from the end, never changed where it is.
