# Bars, tabs and scroll

1. A bar at the bottom ends exactly at the edge of the screen, and takes its height from its layers. 2 px outside is already a fault.
2. The content leaves room for the bar at its end: the last row must be seen whole when scrolled to the end.
3. A strip that reaches the edges (tabs, chips) is **outside** the padded column and has its own padding inside. Never a negative margin to get out of a column.
4. A strip that starts scrolled, to show the chosen tab, uses the variant or the alignment of the component for it. Never moved with a negative margin: Penpot draws it, an app does not.
5. A strip that scrolls says it: `scroll` as `horizontal` in Blueprint. The last thing seen is cut by the edge of the screen, not by a margin before it.
6. A switch between options has no fixed width: it is as wide as its options, or it fills its place. A fixed one cuts the texts in another language. Its texts are never cut nor end in an ellipsis.
7. When a switch fills, its width divides into whole units between its options: with 4 options and 8 of padding, 382 and not 380. Half units come out blurred.
8. The empty piece at the end of the content that leaves room for a bar pinned over it is a component whose `systemBar` is `pinned` in Blueprint: the app gives it the height of the real bar. The bars of the phone are `status` and `navigation`.
9. The same strip in several screens uses the same variant in all of them. Two ways of imitating the same thing come out as two different apps.
10. A link or an icon at the edge of what scrolls has room for its hover inside it: split the gap with what is over it, as 16 outside and 16 of padding inside, so nothing moves. The build says the pixels that are missing.
