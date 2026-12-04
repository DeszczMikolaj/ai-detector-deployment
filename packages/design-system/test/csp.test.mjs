import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { findCspViolations } from "../scripts/lib/csp.mjs";

describe("findCspViolations", () => {
  it("accepts markup with same-origin external files only", () => {
    const html = `<!doctype html><html><head>
      <link rel="stylesheet" href="../dist/admin.css">
      <script src="app.js" defer></script></head>
      <body><svg viewBox="0 0 10 10"><rect x="1" width="4" class="chart__mark--ai"/></svg></body></html>`;
    expect(findCspViolations(html)).toEqual([]);
  });

  it.each([
    ['<p style="color:red">x</p>', "inline style attribute"],
    ["<style>p{}</style>", "inline <style> element"],
    ["<script>alert(1)</script>", "inline <script>"],
    ['<button onclick="go()">x</button>', "inline event handler"],
    ['<link rel="stylesheet" href="https://cdn.example.com/x.css">', "external resource"],
    ['<img src="//cdn.example.com/x.png" alt="">', "external resource"],
    ['<a href="javascript:void(0)">x</a>', "javascript: URL"],
  ])("flags %s", (html, kind) => {
    const violations = findCspViolations(html);
    expect(violations.map((v) => v.kind)).toContain(kind);
    expect(violations[0].line).toBe(1);
  });

  it("allows external links in <a href> (navigation is not a loaded resource)", () => {
    expect(findCspViolations('<a href="https://www.w3.org/TR/WCAG22/">WCAG</a>')).toEqual([]);
  });

  it("reports the line number of each violation", () => {
    const html = "<p>ok</p>\n<p>ok</p>\n<p style='x'>bad</p>";
    expect(findCspViolations(html)).toEqual([{ kind: "inline style attribute", line: 3 }]);
  });
});

describe("preview/index.html", () => {
  it("has no inline styles, inline scripts or CDN resources", () => {
    const html = readFileSync(new URL("../preview/index.html", import.meta.url), "utf8");
    expect(findCspViolations(html)).toEqual([]);
  });
});
