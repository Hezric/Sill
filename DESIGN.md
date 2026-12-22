# A single column on both screens

Use the current window width in dp. On a Fold 7, inspect cover (1080 × 2520)
and inner (1968 × 2184) in both light and dark themes. These are test surfaces.
Never select layouts by device name or pixel dimensions.

A scrollable shell centers one vertical column, applies system bar insets once
and uses [compact dimensions](res/values/dimens.xml) with [wide overrides](res/values-w600dp/dimens.xml).
Keep the same reading order across a fold. Preserve edits and scroll state.
Let long labels wrap and stack actions before they collide at 200% font size.
Use start/end alignment, native focus order and localized text.

Material You roles live in [day](res/values/colors.xml) and [night](res/values-night/colors.xml).
Use sill_ink for body text and sill_ink_variant for secondary text and group
headings. Reserve sill_outline for icons and strokes. On the black night page,
sill_card provides the surface contrast. Use heading() once per group, aligned
with the card content. Keep adjacent cards sill_group_gap apart and leave the
24dp gap above each heading and 8dp below it. Card padding grows from 20dp to
24dp at 600dp window width.

A sill_status is a thin outlined tag with a decorative dot, regular-weight
13sp text and no click, ripple or focus action. Use sill_outline_variant
for its border and a 6dp dot with a 6dp gap. Put it beside or under the heading.
Reserve trailing controls for actions. A filled sill_primary identifies the
main action, sill_tonal a secondary action. Both are pills with pressed and
disabled feedback. A single action aligns to the end. Group related actions
with actions() in reading order. Keep 8dp between them. The 40dp pill sits
inside a touch target at least 48dp high and grows with wrapped text.
Use a text link for navigation. Preserve sill_target touch bounds and TalkBack names. Text must carry state independently of color.

Expose a switch only for a persistent choice with a distinct user outcome.
When a capability is missing, explain its consequence beside the affected
action. Request access on that action. Keep unrelated controls usable.
