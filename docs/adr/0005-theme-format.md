# 0005 — Theme format: declarative documents in a ZIP, no code

- Status: Accepted
- Date: 2026-12-15
- Blueprint: D5 ([theme format](../blueprint/02-theme-format.md))

## Context

Themes must be safe to download, previewable in a browser, validatable, and maintainable across years of launcher versions, while giving designers enough range to build entirely different interfaces.

## Decision

- A theme is a ZIP file with the extension `.odtheme`. A module pack is the same container with the extension `.odmodule`.
- Content: JSON documents (manifest, theme, shell, pages, components) and approved asset types: PNG and JPEG images, a restricted SVG subset for icons, TTF and OTF fonts, optional translations, previews and licence texts.
- **No executable content.** Dynamic behaviour is limited to:
  - a small expression language without loops, assignments, user-defined functions or side effects;
  - named UI state variables;
  - actions from a fixed catalog.
- Three independent version numbers: format major, engine feature level, theme version. Device-dependent abilities are capabilities, separate from versions.
- The format becomes 1.0 only after the full round trip (Studio → launcher → Studio) has passed. Before that it may change without migrations.

## Alternatives considered

- **Scripts in themes** (JavaScript, Lua, WebAssembly): rejected for security on unpatched devices, start-up cost, and because the Studio preview could no longer be trusted.
- **Adopting an existing format** (Rive, QML, a server-driven UI framework): each fails on the API floor, on openness of tooling, or on containing code. See [architecture 1.5](../blueprint/01-architecture.md#15-existing-formats-and-tools-considered).
- **One large JSON file:** harder to review in version control and to load page by page.
- **A binary format:** faster to load, but opaque. The launcher gets the speed from its own compiled cache instead.

## Consequences

- Custom physics, 3D, shaders and video backgrounds are outside what a theme can do. They would need new engine primitives.
- Every format feature is a permanent commitment that both painters must honour, so the node list stays short.
- Validation can be complete, because there is nothing to execute.
