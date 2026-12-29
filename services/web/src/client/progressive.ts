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

  // "Wstaw przykład": the link loads the page with the example in the field. Here only the
  // field changes, so a result below stays, and own text is never replaced without asking.
  // Empty at first: text already in the field may be the user's own, sent before this ran.
  let inserted = "";
  for (const link of form.querySelectorAll<HTMLAnchorElement>("a[data-example]")) {
    link.addEventListener("click", (event) => {
      if (event.ctrlKey || event.metaKey || event.shiftKey) return;
      event.preventDefault();
      const own = textarea.value.trim() !== "" && textarea.value !== inserted;
      if (own && !window.confirm(form.dataset.msgReplace ?? "")) return;
      void insertExample(link.href);
    });
  }
  const insertExample = async (href: string) => {
    try {
      const page = new DOMParser().parseFromString(await (await fetch(href)).text(), "text/html");
      const text = page.querySelector<HTMLTextAreaElement>("textarea[name=text]")?.value;
      if (!text) throw new Error("no example");
      textarea.value = inserted = text;
      update();
      textarea.focus();
      textarea.setSelectionRange(0, 0);
    } catch {
      window.location.assign(href);
    }
  };

  // Honest waiting: after 3 s say that the model may be starting (no fake progress).
  // The same texts go to a live region, so screen readers announce them too.
  const coldStart = form.querySelector<HTMLElement>("[data-cold-start]");
  const live = document.querySelector<HTMLElement>("[data-evaluate-status]");
  const announce = (text: string) => {
    if (live) live.textContent = text;
  };
  let timer: ReturnType<typeof setTimeout> | undefined;
  form.addEventListener("htmx:beforeRequest", () => {
    clearTimeout(timer);
    announce(form.dataset.msgPending ?? "");
    timer = setTimeout(() => {
      coldStart?.removeAttribute("hidden");
      announce(form.dataset.msgColdStart ?? "");
    }, COLD_START_HINT_MS);
  });
  form.addEventListener("htmx:afterRequest", () => {
    clearTimeout(timer);
    coldStart?.setAttribute("hidden", "");
    // The result or error heading receives focus, which screen readers read out.
    announce("");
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
