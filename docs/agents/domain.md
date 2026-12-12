# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

## Before exploring, read these

- **`GLOSSARY-MAP.md`** at the repo root. It points at the one glossary,
  `docs/glossary/GLOSSARY.md`. Search it for the terms in your area rather than reading it whole.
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
│   ├── adr/                           ← every decision
│   └── glossary/GLOSSARY.md           ← the one glossary
└── app/
```

A new term goes in the glossary's section for its area.

## Use the glossary's vocabulary

When your output names a domain concept (in an issue title, a refactor proposal, a hypothesis, a test name), use the term as defined in the glossary for that context. Don't drift to synonyms the glossary explicitly avoids.

If the concept you need isn't in the glossary yet, that's a signal: either you're inventing language the project doesn't use (reconsider) or there's a real gap (note it for `/domain-modeling`).

## Flag ADR conflicts

If your output contradicts an existing ADR, surface it explicitly rather than silently overriding:

> _Contradicts ADR-0007 (event-sourced orders), but worth reopening because…_
