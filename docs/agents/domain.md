# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

Layout: **single-context** (one `CONTEXT.md` + `docs/adr/` at the repo root).

## Before exploring, read these

- **`docs/kontekst-projektu.md`**: project assumptions, the **source of truth** (see `AGENTS.md`). It wins over any other doc.
- **`CONTEXT.md`** at the repo root: the domain glossary (created lazily, may not exist yet).
- **`docs/adr/`**: read ADRs that touch the area you're about to work in. Start from `docs/adr/README.md`: it indexes every ADR and records which ones are superseded or refined by later ones.
- **`docs/etapy/`**: the final milestone documents (PDF, Polish). Read the pages that touch your task with the Read tool's `pages` parameter (page numbers below are physical PDF pages, which match the printed ones). Start from `docs/etapy/README.md`.
  - **`etap4-projekt-prototypu-v1.0.pdf`** (59 pages) is the **prototype design, the de facto spec** for current work. Treat it as the spec when a skill asks for one; don't write a new spec for the whole prototype. Map: scope and requirements in the prototype p. 2–3; use cases p. 4–7; high-level design and components p. 8–11; frontend (web, admin-ui, inference data contract) p. 12–25; backend (inference, admin-api, release/promotion/rollback, pipeline infra, CI/CD, costs) p. 26–35; database and retraining pipeline (data model, states, pool, evaluation, promotion) p. 35–56; agreements U-01…U-34 and changes vs stage III p. 56–59.
  - **`etap5-harmonogram-realizacji-prototypu-v1.0.pdf`** (18 pages) is the **implementation plan**: tasks `P01…P14` (P. Stangret, frontend), `M01…M11` (M. Deszcz, backend and infra), `R01…R08` (R. Rubaszek, database and pipeline) and integration tasks `Z01…Z07`, each with dependencies. Task table p. 3–4, dependency network p. 4–6, critical path p. 6–7, calendar p. 7–9, per-part plans p. 11–18. When splitting work into issues, use these task IDs in titles and their dependencies as blocking edges.
  - ADR-0018…0024 are proposed in etap IV (ch. 8) but not yet in `docs/adr/`. Until they land, etap IV is the source of their content.

### Precedence when docs disagree

1. `docs/kontekst-projektu.md`: goals and assumptions.
2. Accepted ADRs in `docs/adr/`, as indexed in `docs/adr/README.md`.
3. Etap IV design (newer than ADR-0001…0017; ch. 8.1 lists deliberate changes vs stage III). Where it refines an ADR without superseding it, follow etap IV and flag the gap so an ADR can be added.
4. Older working docs, kept as history: `docs/architecture/` (container diagram as of 2026-10-31), `docs/design/retraining-pipeline-brief.md` (questions etap IV ch. 7 answers), `docs/spikes/` (measurements). Use them for background, not as current design.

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
