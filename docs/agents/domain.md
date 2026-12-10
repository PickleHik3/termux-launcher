# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

## Before exploring, read these

- **`GLOSSARY-MAP.md`** at the repo root. This repo is multi-context: it points at three glossaries,
  `docs/glossary/{shared,classic,terl}/GLOSSARY.md`. Read Shared and the one for the desktop the
  code path runs under (Terl when it checks `isTerlDesktopEnabled()` or lives in `tiling/`,
  `controlbar/`, `editmode/`; Classic otherwise). Search them for the terms in your area rather
  than reading them whole.
- **`docs/adr/`**: read ADRs that touch the area you're about to work in. ADRs are system-wide;
  there are no per-context ADR folders.

If any of these files don't exist, **proceed silently**. Don't flag their absence; don't suggest
creating them upfront. The `/domain-modeling` skill (reached via `/grill-with-docs` and
`/improve-codebase-architecture`) creates them lazily when terms or decisions actually get
resolved.

## File structure

```
/
├── GLOSSARY-MAP.md
├── docs/
│   ├── adr/                           ← every decision, both desktops
│   └── glossary/
│       ├── shared/GLOSSARY.md         ← words both desktops use
│       ├── classic/GLOSSARY.md        ← the wall, Terl off (the default)
│       └── terl/GLOSSARY.md           ← the tiling desktop
└── app/
```

A new term goes in Shared when it means the same with either desktop, otherwise in the desktop's
own glossary. A word both desktops define differently is listed under "Same word, two meanings" in
the map.

## Use the glossary's vocabulary

When your output names a domain concept (in an issue title, a refactor proposal, a hypothesis, a test name), use the term as defined in the glossary for that context. Don't drift to synonyms the glossary explicitly avoids.

If the concept you need isn't in the glossary yet, that's a signal: either you're inventing language the project doesn't use (reconsider) or there's a real gap (note it for `/domain-modeling`).

## Flag ADR conflicts

If your output contradicts an existing ADR, surface it explicitly rather than silently overriding:

> _Contradicts ADR-0007 (event-sourced orders), but worth reopening because…_
