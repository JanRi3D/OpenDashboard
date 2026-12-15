# 0013 — Licence: Apache-2.0

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D13, question Q6

## Context

The project is meant for long-term community development. Its format should become something others build on: theme authors, integration authors and possibly head-unit vendors. The licence decides who may do what with the code and how much friction contributors meet.

## Decision

- Everything in this repository is licensed under **Apache-2.0**: specification, engine, launcher, Studio, provider SDK, tools and the default theme.
- Third-party material keeps its own licence. Each bundled font or artwork ships with its licence text; the default theme's typeface, Outfit, is under the SIL Open Font License, to be verified against the font's own licence file when it is added.
- Community themes and modules state their own licence in their manifest.
- Contributions are accepted with a Developer Certificate of Origin sign-off on each commit. No contributor licence agreement.

## Alternatives considered

- **GPL-3.0 for launcher and Studio, Apache-2.0 for specification and SDK:** would oblige anyone who distributes a modified launcher, including head-unit vendors, to publish their changes. Rejected in favour of lowest friction and widest adoption. This was a value choice, not a technical one.
- **MPL-2.0:** file-level copyleft as a middle path. Less familiar to contributors.

## Consequences

- Vendors may ship closed modified versions. Improvements are not guaranteed to flow back.
- Integration authors can link the SDK from apps under any licence.
- The explicit patent grant of Apache-2.0 applies to all contributions.
- A `LICENSE` file and a contribution guide are added in Phase 0.
