# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

Layout: **single-context** (one `CONTEXT.md` + `docs/adr/` at the repo root).

## Before exploring, read these

- **`docs/kontekst-projektu.md`**: the original project assumptions (goals, functions, non-functional requirements). Later decisions refine it; see the precedence rule below.
- **`CONTEXT.md`** at the repo root: the domain glossary (created lazily, may not exist yet).
- **`docs/adr/`**: read ADRs that touch the area you're about to work in. Start from `docs/adr/README.md`: it indexes every ADR and records which ones are superseded or refined by later ones.
- **`docs/etapy/`**: the final milestone documents (PDF, Polish). Read the pages that touch your task with the Read tool's `pages` parameter (page numbers below are physical PDF pages, which match the printed ones). Start from `docs/etapy/README.md`.
  - **`etap4-projekt-prototypu-v1.0.pdf`** (59 pages) is the **prototype design, the de facto spec** for current work. Treat it as the spec when a skill asks for one; don't write a new spec for the whole prototype. Map: scope and requirements in the prototype p. 2–3; use cases p. 4–7; high-level design and components p. 8–11; frontend (web, admin-ui, inference data contract) p. 12–25; backend (inference, admin-api, release/promotion/rollback, pipeline infra, CI/CD, costs) p. 26–35; database and retraining pipeline (data model, states, pool, evaluation, promotion) p. 35–56; agreements U-01…U-34 and changes vs stage III p. 56–59.
  - **`etap5-harmonogram-realizacji-prototypu-v1.0.pdf`** (18 pages) is the **implementation plan**: tasks `P01…P14` (P. Stangret, frontend), `M01…M11` (M. Deszcz, backend and infra), `R01…R08` (R. Rubaszek, database and pipeline) and integration tasks `Z01…Z07`, each with dependencies. Task table p. 3–4, dependency network p. 4–6, critical path p. 6–7, calendar p. 7–9, per-part plans p. 11–18. When splitting work into issues, use these task IDs in titles and their dependencies as blocking edges.
  - ADR-0018…0024 are proposed in etap IV (ch. 8) but not yet in `docs/adr/`. Until they land, etap IV is the source of their content.

### Precedence when docs disagree

**The most recent documented decision wins**, whichever document it is in. Judge recency by the decision's date (ADR date, milestone document date, `Stan na` / `Data` lines), not by the file's last commit.

- Current order of recency, oldest first: `docs/kontekst-projektu.md` (assumptions) → ADR-0001…0017 (Oct–Nov 2026; superseding ones listed in `docs/adr/README.md`) → etap IV design (24.11.2026; ch. 8.1 lists deliberate changes vs stage III) → etap V plan (29.11.2026). A new ADR or document version dated later wins over all of these.
- Older working docs (`docs/architecture/` as of 2026-10-31, `docs/design/retraining-pipeline-brief.md` of 2026-11-02, `docs/spikes/`) lose to anything newer that covers the same point; use them for background.
- Following a newer decision over an older doc is a conflict: report it as below.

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

## Highlight every conflict

Every contradiction you find, between two docs or between your work and a doc, must be highlighted in **all three** places, never resolved silently:

1. **Your reply** to the user: a separate `Sprzeczności` paragraph before anything else.
2. **The commit message**: a `Conflicts:` block in the body, one line per conflict.
3. **The PR description**: a `## Sprzeczności w dokumentacji` section (write `Brak.` when there are none).

Each entry names both sources and dates, which one you followed and why, and what should be updated:

> _ADR-0005 (FastAPI, 2026-10) vs ADR-0011 (Spring Boot, 2026-11): followed ADR-0011 (newer). ADR-0005 index row already marks it superseded._

If the task itself contradicts the most recent documented decision, stop and ask before doing it.
