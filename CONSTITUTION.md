# Sill Constitution

## Core Principles

### I. Native composition

Maintainers keep the core compilable with the Android SDK and Java alone. A consumer can omit every privileged adapter. This keeps a small app independent of other apps' dependencies.

### II. Portable settings

Every settings transport enforces the same application-owned allowlist before reading or replacing persistent state. Secrets and device grants stay outside that boundary. A failed import preserves the last valid state.

### III. Adaptive presentation

UI contributors verify one reading order across narrow and wide windows, font scaling and both color modes. The available window determines layout so a fold preserves the user's place.

## Governance

- This section is the sole authority for governing the constitution and project-level definitions. Within project files, this constitution is the highest authority for product and development principles; `AGENTS.md`, templates, skills, requirements, designs, plans, tickets, and implementation may only apply or reference it and must not redefine, override, or weaken it.
- Each core principle must cover exactly one topic and identify the responsible subject, scope, decision criteria, and enforceable constraints. Principles must state responsibilities positively, remain concrete and checkable, and translate into requirements, designs, plans, tickets, implementation, or acceptance checks.
- Every canonical fact, project rule, or definition must have exactly one authoritative owner. That owner must identify its name, scope, decision criteria, and maintenance location; fields, formats, enums, decision rules, path rules, and normative examples must be defined there. Other artifacts may reference that owner or identify themselves as derived, but must not redefine the content or become a competing authority.
- Machine-readable definitions must be published by their authoritative location. Other files must reference an existing definition by path, section, rule name, schema, or code symbol rather than copy, redefine, or paraphrase it. When multiple definitions exist, consolidate them before updating references.
- An agent must not amend this constitution on its own. Only an explicit user request or explicit approval of a specific amendment authorizes a write. Ordinary development, fixes, refactors, upgrades, cleanup, synchronization, or other tasks do not imply amendment approval. When an agent believes an amendment is needed, it may explain the reason and recommendation but must wait for the user's decision.
- An explicitly approved amendment must record its reason and impact, update the version and amendment date, and synchronize only genuinely affected authoritative references and enforcement rules. It must not bundle unrelated changes or leave conflicting duplicate definitions.
- Requirements, designs, plans, tickets, implementation, and acceptance must comply with this constitution. On conflict, the agent must identify the exact conflict and impact before continuing the affected work; it must not silently deviate or approve an exception.
- Versions follow semantic versioning: MAJOR for breaking redefinitions of principles or governance, MINOR for new principles or substantive expansion, and PATCH for clarification or other non-semantic corrections.

**Version**: 1.0.0 | **Ratified**: 2026-12-22 | **Last Amended**: 2026-12-22
