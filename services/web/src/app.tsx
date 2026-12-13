import { Hono } from "hono";
import { evaluationConfig } from "./config.ts";
import type { AppEnv } from "./env.ts";
import { logEvent } from "@tai-detektor/worker-shared/log";
import { messages } from "./messages-pl.ts";
import { accessLog } from "./middleware/access-log.ts";
import { evaluationBodyLimit } from "./middleware/body-limit.ts";
import { evaluationRateLimit } from "./middleware/rate-limit.ts";
import { requestId } from "./middleware/request-id.ts";
import { securityHeaders } from "./middleware/security-headers.ts";
import { ArticlePage, HomePage } from "./views/pages.tsx";
import { renderError, renderPage } from "./views/render.tsx";

export function createApp() {
  const app = new Hono<AppEnv>();

  // Order matters: the id exists before anything logs; headers wrap every response,
  // including errors and 404 rendered below.
  app.use("*", requestId, accessLog, securityHeaders);

  app.get("/", (c) => renderPage(c, { title: messages.home.title, current: "home", children: <HomePage /> }));

  app.get("/methodology", (c) =>
    renderPage(c, {
      title: messages.methodology.title,
      current: "methodology",
      children: <ArticlePage {...messages.methodology} />,
    }),
  );

  app.get("/privacy", (c) =>
    renderPage(c, {
      title: messages.privacy.title,
      current: "privacy",
      children: <ArticlePage {...messages.privacy} />,
    }),
  );

  // Liveness only: never calls the evaluation service (etap IV, tab. 10).
  app.get("/healthz", (c) => c.json({ status: "ok" }));

  // Evaluation entry point. P07 provides the guards; P11 replaces the handler body
  // with the call to POST /evaluate (contract C1).
  app.post("/analyze", evaluationBodyLimit, evaluationRateLimit, (c) => {
    if (evaluationConfig(c.env) === null) {
      logEvent("evaluation_unavailable", { request_id: c.get("requestId"), reason: "not_configured" });
      return renderError(c, 503, messages.errors.unavailable);
    }
    return renderError(c, 501, messages.errors.notImplemented);
  });

  app.notFound((c) => renderError(c, 404, messages.errors.notFound));

  app.onError((err, c) => {
    // Error name only: messages may echo input in the future.
    logEvent("unhandled_error", { level: "error", request_id: c.get("requestId"), error: err.name });
    return renderError(c, 500, messages.errors.internal);
  });

  return app;
}
