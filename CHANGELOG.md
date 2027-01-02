# Changelog

## [0.3.0]

Settings sheets now slide as one card, and steppers can show a reading without moving their controls. The foldable test runner checks both screen sizes in light and dark themes. If you adopted the earlier development signature, remove the signature and traits arguments from `aboutSheet` and pass the repository URL immediately after the icon resource.

### Features

- adapt refresh rate and grouped controls
- add grouped settings rows and dialogs
- refine sheets and stepper controls
- launch declarative foldable Android emulators
- add a scrollable two-action choice dialog
- add four-form geometry gate
- lock AVD names and isolate UI gate
- show read-only values in stepper rows

### Fixes

- fit about sheets to the trailing pane **BREAKING**
- normalize Windows output newlines
- switch physical displays when folding
- reject stale fold profiles that activate both displays
- enforce single-display runtime health
- harden gate evidence and AVD reuse
- resolve project identity and track AVD shutdown
- shrink sheet close circle to 32dp
- make sheet close ripple transparent at rest
- slide the entire card and use a downward chevron
- separate AVD identity from repository policy

### Performance

- cache and parallelize offline verification

## [0.2.0]

Keep the preview in sight as your phone unfolds. Common actions stay close on the cover, while the full set of controls opens beside the preview on a wider screen. Adjust values one step at a time or drag the slider.

### Features

- adapt expressive controls across folds

## [0.1.1]

Managed exports now grant the storage group read access for `adb pull` on POSIX storage. Settings screens gain clearer headings, stronger night contrast and buttons that stack when space runs out. If you implement `Components` yourself, add `heading()` and `actions()` before updating your pin.

### Fixes

- restore managed exports and adapt settings layouts

## [0.1.0]

Android apps can now keep settings in one column across screen sizes and use the same validation rules for file imports and managed transfers. Pin the source release and select the components your app needs. Privileged integrations remain opt-in.

### Features

- define native Android contracts
- add native views and safe transfers
