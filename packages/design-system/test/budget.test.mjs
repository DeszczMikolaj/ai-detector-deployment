import { describe, expect, it } from "vitest";
import { BUDGET_BYTES, checkBudget, formatReport, gzipSize } from "../scripts/lib/budget.mjs";

describe("gzipSize", () => {
  it("returns the compressed size in bytes", () => {
    const repetitive = Buffer.from(".a{color:red}".repeat(1000));
    const size = gzipSize(repetitive);
    expect(size).toBeGreaterThan(0);
    expect(size).toBeLessThan(repetitive.length / 10);
  });
});

describe("checkBudget", () => {
  it("uses 25 KB (25 * 1024 bytes) as the default per-panel budget (OGR-06)", () => {
    expect(BUDGET_BYTES).toBe(25 * 1024);
  });

  it("passes files at or below the limit and fails files above it", () => {
    const results = checkBudget(
      [
        { name: "web.css", gzipBytes: 1000 },
        { name: "admin.css", gzipBytes: 2000 },
      ],
      2000,
    );
    expect(results.map((r) => r.ok)).toEqual([true, true]);
    expect(results[0]).toMatchObject({ name: "web.css", limit: 2000 });
    expect(checkBudget([{ name: "big.css", gzipBytes: 2001 }], 2000)[0].ok).toBe(false);
  });

  it("applies the default budget when no limit is given", () => {
    expect(checkBudget([{ name: "a.css", gzipBytes: BUDGET_BYTES + 1 }])[0].ok).toBe(false);
  });

  it("rejects an empty file list so a broken build cannot pass silently", () => {
    expect(() => checkBudget([], 2000)).toThrow(/no files/);
  });
});

describe("formatReport", () => {
  it("prints size, limit and status per file", () => {
    const text = formatReport([
      { name: "web.css", gzipBytes: 3072, limit: 25600, ok: true },
      { name: "admin.css", gzipBytes: 30720, limit: 25600, ok: false },
    ]);
    expect(text).toContain("web.css");
    expect(text).toContain("3.0 KB / 25.0 KB");
    expect(text).toMatch(/web\.css.*OK/);
    expect(text).toMatch(/admin\.css.*OVER BUDGET/);
  });
});
