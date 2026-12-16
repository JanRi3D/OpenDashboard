# 0026 — Module files, settings of modules, and what differs per screen

- Status: Provisional. Chosen while building, open for review
- Date: 2026-12-16
- Builds on: [0005](0005-theme-format.md), [0006](0006-extension-model.md), [0008](0008-layout-model.md)
- Roadmap: Phase 7

## Context

The blueprint names module packs, modules with parameters and variants per screen class. It leaves open what exactly a module file contains, what happens if two themes use the same name for different things, and how an editor offers variants without becoming confusing. The roadmap names the last point as the risk of this phase and asks to "keep to parameters and box overrides until real demand appears".

## Decision

**A module file is a small theme without pages.** `.odmodule` is the same container as `.odtheme`, with `"kind": "module"` and a list `modules` in the manifest. Its `theme.json` holds only the tokens, fonts and states the modules need; components, icons and images they use come along, and the licence texts with the fonts. Only the Studio reads it. The launcher refuses it and says what it is for.

**The theme that takes a module in wins.**

| Both have | Result |
|---|---|
| a token of the same name | The one of the receiving theme stays. This is what makes a module fit in |
| a token only the module brings | It is added |
| a component or file of the same name with the same content | One of them is enough |
| the same with other content | The new one gets another name, and everything that refers to it is adapted |
| an action that opens a page the theme does not have | It opens the start page instead |

**What differs from use to use is a setting, and nothing else is.** A use of a module gives values to its parameters and has its own box. There is no changing of single parts inside one use. Whoever needs that turns the use back into single things, or makes a setting.

**Per screen class there are two levels.** A property can have another value on one class (`variants` of the node), or the whole page another document (`variants` of the page). The Studio asks with one switch, "All screens" or "Only …", which of them a change is meant for, marks what differs, and can make it the same again. Things can be added, removed or reordered for one class only after the page has been given a layout of its own.

**The hints about a design are the Studio's, not the engine's.** Size of targets and texts, contrast, things cut off or lying on each other and the colours the launcher borrows are measured on what the engine lays out, but a theme is never refused for them. What the launcher refuses is decided by the engine alone.

**Two functions, `hour` and `minute`,** were added to expressions. Without them a clock with hands cannot be drawn, because `format` gives texts.

## Alternatives considered

- **Modules that keep their own colours:** they would look foreign in every theme, and palettes would not reach them. Whoever wants that can give the colours other names.
- **Letting the launcher install module files:** a theme could then depend on something it does not contain, and the launcher would have to judge which versions fit together. A theme stays complete in itself.
- **Overrides of any property inside a use,** as drawing programs have them: powerful, and the part of those programs people understand least. The roadmap warns against it.
- **Breakpoints freely chosen by the author:** three classes cover the known head units, and an author can look at all of them at once.

## Consequences

- A module that is improved in one theme does not change in others. It has to be brought in again, and then stands beside the old one under another name.
- Translations are not part of a module file yet.
- WOFF2 fonts cannot be read. Unpacking them takes a library of its own, for a file that nearly always exists in another form as well. WOFF, TTF and OTF work.
- The format chapter of the specification describes both. It stays a draft like the rest.
