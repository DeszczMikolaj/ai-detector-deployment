import { Hono } from "hono";
import { evaluationConfig } from "./config.ts";
import type { EvaluateOptions } from "./evaluation/client.ts";
import { evaluate } from "./evaluation/client.ts";
import { codePointLength, MAX_TEXT_CHARS } from "./evaluation/limits.ts";
import { present } from "./evaluation/present.ts";
import type { AppEnv } from "./env.ts";
import { exampleText } from "./examples.ts";
import { logEvent } from "@tai-detektor/worker-shared/log";
import { messages } from "./messages-pl.ts";
import { accessLog } from "./middleware/access-log.ts";
import { evaluationBodyLimit } from "./middleware/body-limit.ts";
import { evaluationRateLimit } from "./middleware/rate-limit.ts";
import { requestId } from "./middleware/request-id.ts";
import { securityHeaders } from "./middleware/security-headers.ts";
import { EvaluationResult } from "./views/evaluation.tsx";
import { InfoPage, MethodologyPage } from "./views/info.tsx";
import { HomePage } from "./views/pages.tsx";
import { renderError, renderPage } from "./views/render.tsx";
import { formText, respondEvaluation, respondEvaluationError } from "./views/respond.tsx";

export interface AppOptions {
  /** Test seam for POST /evaluate (fetch double, short timeout). */
  evaluate?: EvaluateOptions;
}

export function createApp(options: AppOptions = {}) {
  const app = new Hono<AppEnv>();

  // Order matters: the id exists before anything logs; headers wrap every response,
  // including errors and 404 rendered below.
  app.use("*", requestId, accessLog, securityHeaders);

  // ?przyklad=1|2 fills the form with a sample text (WF-C-15); other values are ignored.
  app.get("/", (c) =>
    renderPage(c, {
      title: messages.home.title,
      current: "home",
      scripts: true,
      children: <HomePage text={exampleText(c.req.query("przyklad"))} />,
    }),
  );

  app.get("/methodology", (c) =>
    renderPage(c, {
      title: messages.methodology.title,
      current: "methodology",
      children: <MethodologyPage />,
    }),
  );

  app.get("/privacy", (c) =>
    renderPage(c, {
      title: messages.privacy.title,
      current: "privacy",
      children: <InfoPage {...messages.privacy} />,
    }),
  );

  // Liveness only: never calls the evaluation service (etap IV, tab. 10).
  app.get("/healthz", (c) => c.json({ status: "ok" }));

  // Evaluation (etap IV, UC-K1). Guards first: byte cap before parsing, then the IP limit.
  app.post("/analyze", evaluationBodyLimit, evaluationRateLimit, async (c) => {
    const requestId = c.get("requestId");
    const text = await formText(c);
    const charCount = codePointLength(text);
    const base = {
      request_id: requestId,
      ...(c.get("clientRequestId") ? { client_request_id: c.get("clientRequestId") ?? "" } : {}),
      char_count: charCount,
    };

    // Local checks need no service call (contract C1: 1..20 000 code points).
    if (text.trim() === "") {
      logEvent("evaluation", { ...base, outcome: "empty", status: 422 });
      return respondEvaluationError(c, 422, messages.errors.empty, text);
    }
    if (charCount > MAX_TEXT_CHARS) {
      logEvent("evaluation", { ...base, outcome: "text_too_long_local", status: 413 });
      return respondEvaluationError(c, 413, messages.errors.textTooLong(charCount, MAX_TEXT_CHARS), text);
    }

    const config = evaluationConfig(c.env);
    if (config === null) {
      logEvent("evaluation", { ...base, level: "error", outcome: "not_configured", status: 503 });
      return respondEvaluationError(c, 503, messages.errors.unavailable, text);
    }

    const started = Date.now();
    const outcome = await evaluate(config, text, requestId, options.evaluate);
    const shown = present(outcome);
    logEvent("evaluation", {
      ...base,
      level: shown.logLevel,
      outcome: shown.outcome,
      status: shown.status,
      ...("upstreamStatus" in outcome ? { upstream_status: outcome.upstreamStatus } : {}),
      duration_ms: Date.now() - started,
    });

    if (outcome.kind === "ok") {
      // Contract C1 does not require the echo; a mismatch is logged, the result is shown.
      if (outcome.response.request_id !== requestId) {
        logEvent("request_id_mismatch", { request_id: requestId, upstream_request_id: outcome.response.request_id });
      }
      return respondEvaluation(c, 200, <EvaluationResult response={outcome.response} requestId={requestId} />, text);
    }
    if (shown.retryAfterSeconds !== undefined) c.header("Retry-After", String(shown.retryAfterSeconds));
    return respondEvaluationError(c, shown.status, shown.error ?? messages.errors.badGateway, text);
  });

  app.notFound((c) => renderError(c, 404, messages.errors.notFound));

  app.onError((err, c) => {
    // Error name only: messages may echo input in the future.
    logEvent("unhandled_error", { level: "error", request_id: c.get("requestId"), error: err.name });
    return renderError(c, 500, messages.errors.internal);
  });

  return app;
}
