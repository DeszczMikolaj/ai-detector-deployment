import type { Context } from "hono";
import { raw } from "hono/html";
import type { ContentfulStatusCode } from "hono/utils/http-status";
import { assets } from "../generated/asset-manifest.ts";
import type { AppEnv } from "../env.ts";
import type { GatewayMessage } from "../messages-pl.ts";
import { messages } from "../messages-pl.ts";

interface GatewayPageProps {
  message: GatewayMessage;
  requestId: string;
  action?: { href: string; label: string } | undefined;
}

/** The gateway's own pages (429, 403, 503). Relative URLs only, admin.css from the design system. */
function GatewayPage({ message, requestId, action }: GatewayPageProps) {
  return (
    <html lang="pl">
      <head>
        <meta charset="utf-8" />
        <meta name="viewport" content="width=device-width, initial-scale=1" />
        <meta name="robots" content="noindex" />
        <title>{`${message.title} · ${messages.site.name}`}</title>
        <link rel="stylesheet" href={assets["admin.css"]} />
      </head>
      <body>
        <main id="main" class="mx-auto flex max-w-160 flex-col gap-4 px-6 py-12">
          <h1>{message.title}</h1>
          <p>{message.body}</p>
          {action && (
            <p>
              <a class="btn self-start" href={action.href}>
                {action.label}
              </a>
            </p>
          )}
          <p class="text-help">
            {messages.site.requestIdLabel}: <code>{requestId}</code>
          </p>
        </main>
      </body>
    </html>
  );
}

export function renderGatewayPage(
  c: Context<AppEnv>,
  status: ContentfulStatusCode,
  message: GatewayMessage,
  action?: GatewayPageProps["action"],
) {
  c.set("proxied", false);
  return c.html(
    <>
      {raw("<!DOCTYPE html>")}
      <GatewayPage message={message} requestId={c.get("requestId")} action={action} />
    </>,
    status,
  );
}
