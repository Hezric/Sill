<!-- hezric-kit: rev=5 -->
# Scope

Sill is a public Android source library.

## Authorities

Start with [README](README.md). For visual changes read [DESIGN](DESIGN.md). For APIs, permissions, build inputs or data formats read [the contract](docs/features/contracts.md). Before building locally read [build from source](CONTRIBUTING.md#build-from-source). Before committing or releasing read [Git and checks](CONTRIBUTING.md#git-and-checks) and [Release](CONTRIBUTING.md#release). GitHub Issues is the tracker.

## Verification

With the SDK and Python prepared as in [build from source](CONTRIBUTING.md#build-from-source), run `python -B tools/test_product_policy.py` and `python -B check.py` offline from a Git checkout. Keep fixtures synthetic. Run `truing validate .` locally and `truing run .` before landing. Keep `.config/truing/rubric.yaml` synchronized with the tracked packs.

## Capability contracts

Update the corresponding contract and its boundary tests together. Keep application-specific behavior in consumers.

## Red lines

Only the owner's explicit request or approval of a specific revision authorizes changes to protected principles, authorization boundaries, or their enforcement gates. Ordinary development, fixes, upgrades, and migrations do not grant that authorization; never silently weaken or bypass them.

Keep the core independent of privileged adapters. Every settings transport uses the application allowlist, excludes secrets and device grants, and preserves the last valid state on failure. Maintain one reading order across window sizes, font scales, and color modes; layout follows available window space. The authoritative details and enforcement live in [contracts](docs/features/contracts.md), [design](DESIGN.md), and the [rubric](.config/truing/rubric.yaml). Resolve conflicts explicitly before affected work.

## Public collaboration

Public source, issues, PRs, commits, and documentation are English; `README.zh-CN.md` is the synchronized Chinese version of authoritative `README.md`, phrased natively rather than translated literally. The README and the GitHub About description keep a literary, humane voice; commands, options, and facts stay exact.

Before creating issues or planning delivery, read [Delivery and tracker](CONTRIBUTING.md#delivery-and-tracker). Before committing or integrating, read [Git and checks](CONTRIBUTING.md#git-and-checks). Before handing off, follow [Delivery closeout](CONTRIBUTING.md#delivery-closeout).
