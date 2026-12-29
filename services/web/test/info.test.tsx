/// <reference types="vite/client" />
import { env } from "cloudflare:workers";
import { describe, expect, it } from "vitest";
import { findCspViolations } from "../../../packages/design-system/scripts/lib/csp.mjs";
import { createApp } from "../src/app.tsx";
import type { EvaluateResponse } from "../src/evaluation/contract.ts";
import { featureDictionaryV2 } from "../src/lib/feature-dictionary.v2.ts";
import { messages } from "../src/messages-pl.ts";
import { ANCHORS, featureAnchor, methodologyHref } from "../src/views/anchors.ts";
import { errorAction } from "../src/views/error-action.ts";
import { ErrorBox, EvaluationResult } from "../src/views/evaluation.tsx";

const FIXTURES = import.meta.glob<EvaluateResponse>("../../../contracts/inference/fixtures/ok-*.json", { eager: true, import: "default" });
const REQUEST_ID = "0193f2c4-7b1e-7c3a-9d2e-5f1a2b3c4d99";

function html(element: unknown): string {
  if (element instanceof Promise) throw new Error("views must render synchronously");
  return String(element);
}
const page = async (path: string) => (await createApp().request(path, {}, env)).text();
/** Links of the table of contents only (the page also has the skip link to #main). */
const toc = (markup: string) => hrefs(/<nav aria-labelledby="toc-title">[\s\S]*?<\/nav>/.exec(markup)?.[0] ?? "", "");
const ids = (markup: string) => [...markup.matchAll(/\sid="([^"]+)"/g)].map((m) => m[1] ?? "");
const hrefs = (markup: string, prefix: string) =>
  [...markup.matchAll(new RegExp(`href="${prefix}#([^"]+)"`, "g"))].map((m) => m[1] ?? "");

describe("errorAction (UC-K4, tab. 11)", () => {
  it.each([
    [413, "edit"],
    [422, "edit"],
    [429, "retry"],
    [502, "retry"],
    [503, "retry"],
    [504, "retry"],
    [400, "none"],
    [404, "none"],
    [500, "none"],
  ] as const)("%i → %s", (status, action) => {
    expect(errorAction(status)).toBe(action);
  });
});

describe("ErrorBox", () => {
  const message = { title: "Tytuł", body: "Treść" };

  it.each([429, 502, 503, 504])("offers a retry button that submits the evaluation form for %i", (status) => {
    const markup = html(<ErrorBox message={message} requestId={REQUEST_ID} status={status} />);
    expect(markup).toContain('<button class="btn btn--secondary" type="submit" form="evaluate-form" data-retry="">');
    expect(markup).toContain(messages.errors.actions.retry);
    expect(markup).not.toContain("data-edit-text");
    expect(markup).toContain(`data-error-status="${String(status)}"`);
    expect(markup).toContain(REQUEST_ID);
    expect(markup).toContain('role="alert"');
  });

  it.each([413, 422])("links to the text field instead of retrying for %i", (status) => {
    const markup = html(<ErrorBox message={message} requestId={REQUEST_ID} status={status} />);
    expect(markup).toContain('href="#text"');
    expect(markup).toContain(messages.errors.actions.edit);
    expect(markup).not.toContain("data-retry");
  });

  it("explains the cold start only at 504", () => {
    expect(html(<ErrorBox message={message} requestId={REQUEST_ID} status={504} />)).toContain(methodologyHref("coldStart"));
    expect(html(<ErrorBox message={message} requestId={REQUEST_ID} status={502} />)).not.toContain(methodologyHref("coldStart"));
  });

  it("offers nothing for other statuses", () => {
    const markup = html(<ErrorBox message={message} requestId={REQUEST_ID} status={500} />);
    expect(markup).not.toContain("data-retry");
    expect(markup).not.toContain("data-edit-text");
  });
});

describe("GET /methodology", () => {
  it("has every anchor the result links to, a 38-feature glossary and unique ids", async () => {
    const markup = await page("/methodology");
    const pageIds = ids(markup);
    for (const id of Object.values(ANCHORS)) expect(pageIds, id).toContain(id);
    for (const name of Object.keys(featureDictionaryV2)) expect(pageIds).toContain(featureAnchor(name));
    expect(Object.keys(featureDictionaryV2)).toHaveLength(38);
    expect(new Set(pageIds).size).toBe(pageIds.length);
    expect(findCspViolations(markup)).toEqual([]);
    expect(markup).not.toContain("<script");
  });

  it("says what to do with a result and which risks are not measured", async () => {
    const markup = await page("/methodology");
    expect(markup).toContain("Poproś o szkice, notatki i historię wersji dokumentu.");
    expect(markup).toContain("nie może być jedyną podstawą decyzji");
    expect(markup).toContain("nie jest przeznaczone do oceniania prac zaliczeniowych i egzaminów");
    expect(markup).toContain("nie zmierzyliśmy tego ryzyka");
  });

  it("keeps the section ids of the catalogue and the anchors table in step", () => {
    const sectionIds = messages.methodology.sections.map((s) => s.id);
    for (const [key, id] of Object.entries(ANCHORS)) {
      if (key !== "glossary") expect(sectionIds, key).toContain(id);
    }
  });

  it("lists every section in the table of contents, and each entry resolves", async () => {
    const markup = await page("/methodology");
    const entries = toc(markup);
    expect(entries).toEqual([...messages.methodology.sections.map((s) => s.id), ANCHORS.glossary]);
    for (const id of entries) expect(ids(markup)).toContain(id);
  });
});

describe("result → /methodology links (WF-C-13)", () => {
  it.each(Object.keys(FIXTURES))("%s links only to anchors that exist, in a new tab", async (path) => {
    const response = structuredClone(FIXTURES[path] as EvaluateResponse);
    const markup = html(<EvaluationResult response={response} requestId={REQUEST_ID} />);
    const targets = hrefs(markup, "/methodology");
    expect(targets.length).toBeGreaterThanOrEqual(4);
    const methodologyIds = ids(await page("/methodology"));
    for (const id of targets) expect(methodologyIds).toContain(id);
    for (const link of markup.match(/<a href="\/methodology#[^>]+>/g) ?? []) {
      expect(link).toContain('target="_blank"');
      expect(link).toContain('rel="noopener"');
    }
    expect(markup).toContain(`<span class="sr-only"> ${messages.site.newTab}</span>`);
  });

  it("links the uncalibrated score, the windows mode and the OOD flag to their terms", () => {
    const render = (name: string) => {
      const entry = Object.entries(FIXTURES).find(([p]) => p.endsWith(`/${name}.json`));
      return html(<EvaluationResult response={structuredClone(entry?.[1] as EvaluateResponse)} requestId={REQUEST_ID} />);
    };
    expect(render("ok-uncalibrated")).toContain(methodologyHref("modelScore"));
    expect(render("ok-whole-ai")).not.toContain(methodologyHref("modelScore"));
    const windows = render("ok-windows-ai-ood");
    expect(windows).toContain(methodologyHref("windows"));
    expect(windows).toContain(methodologyHref("ood"));
    expect(render("ok-whole-human")).not.toContain(methodologyHref("windows"));
  });
});

describe("GET /privacy (art. 13 RODO, WN-15)", () => {
  it("covers the art. 13 items in sections with a resolving table of contents", async () => {
    const markup = await page("/privacy");
    const sectionIds = messages.privacy.sections.map((s) => s.id);
    expect(sectionIds).toEqual(["administrator", "dane", "cele", "odbiorcy", "okres", "prawa", "dobrowolnosc", "ciasteczka"]);
    for (const id of sectionIds) expect(ids(markup)).toContain(id);
    expect(toc(markup)).toEqual(sectionIds);
    for (const needle of ["art. 13 RODO", "art. 6 ust. 1 lit. f", "Prezesa Urzędu Ochrony Danych Osobowych", "art. 22 RODO", "eu-north-1"]) {
      expect(markup).toContain(needle);
    }
    expect(findCspViolations(markup)).toEqual([]);
    expect(markup).not.toContain("<script");
  });

  it("is linked from the evaluation form", async () => {
    expect(await page("/")).toContain(`<a href="/privacy">${messages.home.privacyLink}</a>`);
  });
});
