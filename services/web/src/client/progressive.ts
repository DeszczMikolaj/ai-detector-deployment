// progressive.js: the only own browser code of the client panel (etap IV, 5.2). Bundled
// by esbuild to an IIFE with a hashed name. Without it the form still works (plain POST).
import type { Limits } from "./estimate.ts";
import { describe, readiness } from "./estimate.ts";

const COLD_START_HINT_MS = 3_000;

function numberFrom(form: HTMLElement, name: string): number {
  return Number(form.dataset[name]);
}

function init(): void {
  const form = document.querySelector<HTMLFormElement>("form[data-evaluate]");
  const textarea = form?.querySelector<HTMLTextAreaElement>("textarea[name=text]");
  const button = form?.querySelector<HTMLButtonElement>("button[type=submit]");
  const status = document.getElementById("text-estimate");
  if (!form || !textarea || !button || !status) return;

  const limits: Limits = {
    minTokens: numberFrom(form, "minTokens"),
    targetTokens: numberFrom(form, "targetTokens"),
    maxChars: numberFrom(form, "maxChars"),
  };
  const templates = {
    empty: form.dataset.msgEmpty ?? "",
    short: form.dataset.msgShort ?? "",
    long: form.dataset.msgLong ?? "",
    ready: form.dataset.msgReady ?? "",
  };

  // Synchronous on purpose: one regex pass over 20 000 characters takes about a
  // millisecond, and requestAnimationFrame does not run in background tabs.
  const update = () => {
    const { ready, message } = describe(readiness(textarea.value, limits), limits, templates);
    button.disabled = !ready;
    status.textContent = message;
  };
  textarea.addEventListener("input", update);
  update();

  // Honest waiting: after 3 s say that the model may be starting (no fake progress).
  const coldStart = form.querySelector<HTMLElement>("[data-cold-start]");
  let timer: ReturnType<typeof setTimeout> | undefined;
  form.addEventListener("htmx:beforeRequest", () => {
    clearTimeout(timer);
    timer = setTimeout(() => coldStart?.removeAttribute("hidden"), COLD_START_HINT_MS);
  });
  form.addEventListener("htmx:afterRequest", () => {
    clearTimeout(timer);
    coldStart?.setAttribute("hidden", "");
    update();
  });

  // Move focus to the new result or error heading so keyboard and screen reader users land on it.
  document.body.addEventListener("htmx:afterSwap", (event) => {
    if ((event.target as Element | null)?.id === "result") {
      document.querySelector<HTMLElement>("#result [data-focus]")?.focus();
    }
  });
}

if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", init);
else init();
