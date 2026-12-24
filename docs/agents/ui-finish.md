# UI finish

The bar for anything that shows on screen: it looks as if it shipped with a current first-party app
(Pixel's launcher and Settings, Material 3), and as if it had always been part of the screen it is on.
Working code gets a change halfway. The case to remember: the Edit Dock sheet was asked to show the
real Dock widgets in place of glyphs. It did, each at its own size on its own line, and it looked
tacked on; the developer had to say so twice.

## 1. Before building

Open the screen the change lands on, and its nearest sibling, and write down what they use: gutter,
gaps, corner, text size, icon size, how selected and disabled look. Use those values and views.

A view moved into a new container was laid out for its old one. Lay it out again for this one: one
size for the group, one centre line, equal cells, names on one baseline.

## 2. Look, fix, look again

Take pictures on an emulator with real content, then `ad zoom` the changed parts beside their
sibling. Go through every line; each miss is a fix and a new picture.

- **Aligned.** Edges, centre lines and baselines match the rows above and below, to the pixel.
- **Even.** Equal gaps between equal things; equal padding left and right, top and bottom.
- **One size per role.** Icons, labels and cells of a row share a size, also in the longest
  language: a row's labels shrink together or not at all.
- **At home.** Colour, corner, weight and glass match the neighbours. Nothing repeats what the
  screen already says.
- **Every state.** Pressed, selected, disabled, empty, one item, many items, long names.
- **Every setting.** Light and dark, large text, turned on its side, three-button navigation,
  keyboard up.
- **Motion.** It starts and ends exactly where the still screen stands (`ad frames`).

Done when you have looked at a picture of each line that applies and can name nothing the developer
would circle.

## 3. Show it

Give the pictures' paths to the reviewer, and in chat say what you saw and corrected. Raise a
weakness you left in before the developer finds it.
