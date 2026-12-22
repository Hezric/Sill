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
Use sill_card on the page, one heading per group and space between groups.
A sill_status is a thin outlined tag with a decorative dot, regular-weight
text and no click, ripple or focus action. Put it beside or under the heading.
Reserve trailing controls for actions. A filled sill_primary identifies the
main action, sill_tonal a secondary action. Both are pills with pressed and
disabled feedback. Use a text link for navigation. Preserve sill_target touch
bounds and TalkBack names. Text must carry state independently of color.

Expose a switch only for a persistent choice with a distinct user outcome.
When a capability is missing, explain its consequence beside the affected
action. Request access on that action. Keep unrelated controls usable.
