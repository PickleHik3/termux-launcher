# UI finish

The bar for anything that shows on screen: it looks as if it shipped with a current first-party app
(Pixel's launcher and Settings, Material 3), and as if it had always been part of the screen it is on.
Working code gets a change halfway. The case to remember: the Edit Dock sheet was asked to show the
real Dock widgets in place of glyphs. It did, each at its own size on its own line, and it looked
tacked on; the developer had to say so twice.

## 1. Before building

A new page, flow, illustration or film starts as a mock-up the developer has said yes to, unless they
handed you the design: a `/lavish` page, moving where the motion is the point. A yes to a choice about
it (which page, which order) is not a yes to how it looks. The case to remember: setup's first redesign
was built on four such choices and half of it was thrown away the same day; the second was built from a
mock-up, and only its words changed.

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
  keyboard up. `app-driver.sh in dark side -- edit workspace Shape -- shot NAME` sets one or several and
  puts them back; the commands open the screen, since a state can restart the app or close edit mode.
- **Motion.** It starts and ends exactly where the still screen stands (`ad frames`).
- **As approved.** When the developer said yes to a picture or mock-up, put it beside the build in
  one picture (`magick approved.png built.png -resize x1200 +append sheet.png`; screenshot a mock-up
  page first). A control that is gone or added, or a tap that does something else, is built as approved
  or asked about. Fix any other difference (a place, a name, an order, a look), or list it.

Done when you have looked at a picture of each line that applies and can name nothing the developer
would circle.

## 3. Show it

When the review starts, give the pictures' paths to the reviewer and show the developer one of them
in chat (the sheet, if there is one), with what you corrected and each difference or weakness you
left in. Don't wait for an answer; a correction that comes before the merge goes into the branch.
