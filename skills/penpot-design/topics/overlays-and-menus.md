# Dialogs, sheets, panels and floating menus

## In the design

1. Decide what it is before drawing: **dialog** (wide window), **sheet** (phone, from the bottom), **panel** or **drawer** (at one side) or **floating menu** (next to what opens it). A menu is never a page.
2. A floating menu `opens` as `menu` in Blueprint, or is named `Orders - Sort (menu) [wide]` without it. Its board hugs its options in both directions: no fixed height, no fixed width without a sizing token, no empty place around. A dialog has a width token, or hugs its content. One board is enough for every width.
3. Its board has the size of the overlay, not of the screen, and says its kind: `opens` of its `screen` in Blueprint (`dialog`, `sheet`, `panel`, `drawer` or `menu`), or its name, as the README explains in *Screens*.
4. It takes its height from its content. Its buttons are seen whole in the smallest phone; if the content is long, the content scrolls and the buttons stay: in Penpot, its header and its buttons are fixed when scrolling.
5. **Every close button has its link**, `Close overlay`, in every board that has one: the X and "Cancel" too. A link in one board does not count for the others.
6. A button that ends the overlay closes it. It does not link to the screen that is already under it: that would open the screen a second time. And when several screens open the same overlay, that link takes the person to a wrong screen from all the others.
7. Several steps of the same panel are several boards linked one to the next. Each one has its own X.

## How it behaves: the default needs nothing said

| Moment | What happens |
|---|---|
| Opens | A dialog fades, a sheet comes up, a panel comes in from its side: from the right if it is at the right. The dark behind it fades |
| A click outside, Escape or the back of the phone | It closes, with the same motion the other way |
| A floating menu opens | It fades, under what was clicked and with the same start, or over it if there is no room. Nothing behind it gets dark |
| An option of a floating menu is clicked | The menu closes, and what the option opens is not on top of it |
| It goes to another step of the same kind | The content changes in its place. No second panel is put on top, and the dark stays as it was |
| A dialog opens over another overlay, as "Are you sure?" | It goes on top, and there is still only one dark behind |
| The button that opened it is clicked twice | It opens once |

*Example: the panel of the assistant had three steps, and each one opened over the one before with its own dark. After a few clicks everything behind it was black, and the X closed nothing because it had no link.*

## Check

Open each one **over its screen**, in the generated app. A picture of the board alone hides all this.

- Close it with the X, with "Cancel", outside and with Escape.
- Go through its steps ten times and look at the dark: it is the same as at the start.
- After closing it, going back once does not open it again.
