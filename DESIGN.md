# A stage that unfolds

Sill interprets Material 3 Expressive with Android 12 platform Views. Let the
subject occupy the screen. Place the controls that change it within reach.
Keep application artwork and permission policy in the host.

## One reading order

Use the available window width. Verify a Fold 7 cover at 360dp and the inner
display at 680dp (also check 1080 × 2520 and 1968 × 2184 physical captures).
At less than 600dp, place the stage above the primary controls. A named
settings action opens the remaining controls in a rounded bottom sheet.
Provide a close action and native Back dismissal. At 600dp and above, divide
the window equally along the fold. Keep the stage on the left and primary
controls followed by settings on the right. Inset system bars once. Keep
touch targets away from the crease. Use the same views across live resizes
and restore selection, disclosure and scroll position after recreation.

Let each pane scroll as a whole when necessary. Avoid nested clipped lists,
pagination, editable numeric fields and engineering footers. Show two remembered
items first, then a localized action with the total count and a collapse action.
Keep backup at the end as one light row with import and export text actions.

## Color, type and motion

The [light](res/values/colors.xml) page is warm porcelain and the
[dark](res/values-night/colors.xml) page is pure OLED black (#000000).
Use ink for labels, ink_variant for explanations, card for quiet surfaces,
tonal for a soft selected shape, primary with on_primary for strong selection
and success for positive feedback. Reserve outline_variant for separators.
Use a single scalloped tonal silhouette behind the host's central artwork.
Keep detailed previews unobstructed. Give changes a short spring return
and honor the platform animation scale.

Use medium 25sp for the subject, medium 16sp for sections, 14sp for controls
and 13sp for captions and segments. Use tabular figures (`tnum`, equivalent to
`tabular-nums`) for changing numbers. Use [shared dimensions](res/values/dimens.xml)
for rounded cards, 8dp outlined status tags and 48dp minimum touch targets.
A read-only badge sits near its subject. Label the default state explicitly
and show saved feedback only after persistence succeeds. Keep actions distinct
from status, with a pill for the primary action and text for navigation.

## Interaction and verification

A grant action replaces the switch until permission is real. On first grant,
enable the capability immediately. Preserve a later explicit opt-out. Revocation
removes effective access. Keep unrelated controls usable. A switch represents
a meaningful persistent choice. Let a segmented group expose a single selection.
For bounded integers pair minus, value and plus with a stepped track. Disable
the button at each limit. Never require a keyboard to change a number.

Inspect both windows in both themes at normal and 200% text size. Check that
long localized labels wrap, actions stack before colliding and every item
remains reachable. Test keyboard, TalkBack, Back, denied grants and a fold
mid-edit. Convey selection, values and outcomes independently of color.
