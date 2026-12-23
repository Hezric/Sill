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
pagination, editable numeric fields and engineering footers. Present each fact once per screen. Never repeat the active selection beside
a heading when the control already communicates it. Fit complete remembered
rows into the measured viewport after system insets, the narrow stage or
wide settings, and all spacing. Keep backup visible before adding a row. Open the full list in a
separate sheet with a localized count action. Keep the stage fixed while
editing. Use a 48dp settings gear on narrow screens and a heading on wide ones.
Keep backup at the end as one light row with import and export text actions.
Use aligned, low-emphasis text actions with 48dp minimum targets and a
ripple for row actions. A full-width sheet header ends with a 48dp close
target. Center a 20dp round-ended glyph in a 36dp circle aligned to the 16dp content inset.

## Color, type and motion

Use distinct surface, container and high container roles in both themes.
Android 14+ resolves system surface roles. Earlier dark pages use #111418.
Activities implementing Expressive.BluePalette use the calibrated blue scale
for blue accents (195–235 degrees, saturation at least 15%). Other hues
retain wallpaper roles. The blue dark container pair is #004880 / #d3e4ff.
Use ink for labels, ink_variant for explanations, card for quiet surfaces,
tonal for a soft selected shape, primary with on_primary for strong selection
and success for positive feedback. Reserve outline_variant for separators.
Use system accent and neutral tones on Android 12+. Map tonal and on_tonal
to the primary container pair, ink_variant to on-surface-variant and
surface_container_highest to the strongest neutral container. Use platform
roles directly from Android 14 onward. Keep tile metrics and
weight fixed across selection, with accessible selected state and no checkmark.
Interpolate selected tile corners and colors over 280ms with spring easing when motion is enabled.
Use a single expressive silhouette behind the host's central artwork.
Keep detailed previews unobstructed. Give changes a short spring return
and honor the platform animation scale. Request the fastest supported mode
at the current physical resolution (120 Hz when available on Fold 7).
Android retains control of actual refresh rate and power policy.

Use medium 25sp for the subject, medium 16sp for sections, 14sp for controls
and 13sp for captions and segments. Use tabular figures (`tnum`, equivalent to
`tabular-nums`) for changing numbers. Use [shared dimensions](res/values/dimens.xml)
for rounded cards, 8dp outlined status tags and 48dp minimum touch targets.
A read-only badge sits near its subject. Label the default state explicitly
and show saved feedback only after persistence succeeds. Keep actions distinct
from status, with a pill for the primary action and text for navigation.

## Interaction and verification

For mutually exclusive destinations, keep one selection group in place.
When using icon tiles, group them directly without a surrounding card or track.
Request access only for the selected destination and retain the previous
selection on denial. Keep the same row height across selections.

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
