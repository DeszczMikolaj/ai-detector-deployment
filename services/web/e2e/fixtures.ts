// Test fixtures of Z04: a client IP of its own per test (EVAL_LIMITER allows 10 evaluations
// per minute per IP; wrangler dev keeps a client-sent CF-Connecting-IP) and a CSP guard that
// fails any test in which the browser reported a Content Security Policy violation.
import { createHash } from "node:crypto";
import AxeBuilder from "@axe-core/playwright";
import type { Page } from "@playwright/test";
import { test as base, expect } from "@playwright/test";

/**
 * 10.x.y.z derived from the test id and the run: distinct between tests and between
 * repeated runs of one test (--repeat-each, retries), which would otherwise share a
 * rate-limit bucket within the same minute.
 */
function clientIp(testId: string): string {
  const [a = 0, b = 0, c = 0] = createHash("sha256").update(testId).digest();
  return `10.${String(a)}.${String(b)}.${String(c)}`;
}

export const test = base.extend<{ cspViolations: string[]; clientIp: string }>({
  // Playwright fixtures must destructure their dependencies; this one has none.
  // eslint-disable-next-line no-empty-pattern
  clientIp: async ({}, use, testInfo) => {
    await use(clientIp(`${testInfo.testId}/${String(testInfo.repeatEachIndex)}/${String(testInfo.retry)}`));
  },
  extraHTTPHeaders: async ({ clientIp }, use) => {
    await use({ "CF-Connecting-IP": clientIp });
  },
  cspViolations: [
    async ({ page }, use) => {
      const violations: string[] = [];
      page.on("console", (message) => {
        const text = message.text();
        if (/Content Security Policy|Refused to (apply|execute|load|connect)/i.test(text)) violations.push(text);
      });
      await use(violations);
      expect(violations, "CSP violations reported by the browser").toEqual([]);
    },
    { auto: true },
  ],
});

export { expect };

/** WCAG 2.2 AA rules of axe-core; the result must be empty (megaprompt §5). */
export async function expectNoAxeViolations(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"]).analyze();
  const summary = results.violations.map((v) => ({ id: v.id, impact: v.impact, nodes: v.nodes.map((n) => n.target.join(" ")) }));
  expect(summary).toEqual([]);
}

/**
 * Synthetic Polish text above the 270-token estimate. Control words for the local
 * /evaluate stand-in (e2e/mock-evaluate.mjs) go into `extra`.
 */
export function sampleText(extra = ""): string {
  const sentence = "To jest syntetyczne zdanie testowe, które opisuje pogodę, pracę i codzienne sprawy mieszkańców miasta. ";
  return `${extra} ${sentence.repeat(30)}`.trim();
}
