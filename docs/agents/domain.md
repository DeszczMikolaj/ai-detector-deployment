# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

Layout: **single-context** (one `CONTEXT.md` + `docs/adr/` at the repo root).

## Before exploring, read these

- **`docs/kontekst-projektu.md`**: project assumptions, the **source of truth** (see `AGENTS.md`). It wins over any other doc.
- **`CONTEXT.md`** at the repo root: the domain glossary (created lazily, may not exist yet).
- **`docs/adr/`**: read ADRs that touch the area you're about to work in. Start from `docs/adr/README.md`: it indexes every ADR and records which ones are superseded or refined by later ones.

If any of these files don't exist, **proceed silently**. Don't flag their absence; don't suggest creating them upfront. The `/domain-modeling` skill (reached via `/grill-with-docs` and `/improve-codebase-architecture`) creates them lazily when terms or decisions actually get resolved.

## Repo conventions for these docs

- `CONTEXT.md` and ADRs are written **in Polish**, like the rest of `docs/`.
- A new ADR is a new file `docs/adr/NNNN-krotki-tytul.md` in the existing format, plus a row in `docs/adr/README.md`. Never edit an accepted ADR: supersede it with a new one and update the old one's status in the index.

## File structure

Single-context repo (most repos):

```
/
├── CONTEXT.md
├── docs/adr/
│   ├── 0001-event-sourced-orders.md
│   └── 0002-postgres-for-write-model.md
└── src/
```

Multi-context repo (presence of `CONTEXT-MAP.md` at the root):

```
/
├── CONTEXT-MAP.md
├── docs/adr/                          ← system-wide decisions
└── src/
    ├── ordering/
    │   ├── CONTEXT.md
    │   └── docs/adr/                  ← context-specific decisions
    └── billing/
        ├── CONTEXT.md
        └── docs/adr/
```

## Use the glossary's vocabulary

When your output names a domain concept (in an issue title, a refactor proposal, a hypothesis, a test name), use the term as defined in `CONTEXT.md`. Don't drift to synonyms the glossary explicitly avoids.

If the concept you need isn't in the glossary yet, that's a signal: either you're inventing language the project doesn't use (reconsider) or there's a real gap (note it for `/domain-modeling`).

## Flag ADR conflicts

If your output contradicts an existing ADR or `docs/kontekst-projektu.md`, stop and surface it explicitly rather than silently overriding:

> _Contradicts ADR-0007 (event-sourced orders), but worth reopening because…_
