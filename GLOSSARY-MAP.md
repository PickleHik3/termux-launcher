# Glossary Map

The language the code, the docs and the developer use, in three glossaries. AGENTS.md carries the
rules; these carry the names. Decisions are in [`docs/adr/`](docs/adr/); developer specs and
research are under [`project-docs/`](project-docs/README.md).

## Contexts

- [Shared](docs/glossary/shared/GLOSSARY.md): words that mean the same with either desktop:
  wallpaper, glass and look, widgets, Linux apps, the terminal, local AI, voice input, settings,
  tlstore, and the project's own words (editions, releases, pong, the seams)
- [Classic](docs/glossary/classic/GLOSSARY.md): the launcher with the Terl desktop off, the
  default: the **wall** of Home and the Terminal, its chrome and dock, the Appearance and Layout
  editors, and the page model of ADR 0015
- [Terl](docs/glossary/terl/GLOSSARY.md): the tiling desktop, on when the setting `terl_desktop`
  is (`isTerlDesktopEnabled()`): the stack of Home and Workspaces, the Dock (the code's control
  bar), panes, and edit mode

## Relationships

- **Classic and Terl** are two desktops over the same app; one setting picks which runs. Work on a
  code path reads the glossary of the desktop it runs under, plus Shared.
- **Both use Shared.** A shared term that behaves differently under Terl says so in an _Under
  Terl_ note in its entry.
- **Same word, two meanings.** These are defined in both Classic and Terl and mean different things
  there: Appearance editor, A–Z index, Border hold, Display, Dock, Float, Home, Home page, Layout
  editor, Overview, Page transition, Pane, Workspace. Name which one you mean when it is not clear
  from the code path.
