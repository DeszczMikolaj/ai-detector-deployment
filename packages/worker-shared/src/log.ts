// The only place that writes logs in the Workers. Values are primitives by type, so a request body
// cannot be passed by accident; callers must never log client text, URLs or query
// strings (ADR-0006, AGENTS.md rule 5) - log route patterns, ids, statuses, timings.

export type LogValue = string | number | boolean;

export function logEvent(event: string, fields: Readonly<Record<string, LogValue>>): void {
  const level = fields.level ?? "info";
  const line = JSON.stringify({ ts: new Date().toISOString(), level, event, ...fields });
  if (level === "error") console.error(line);
  else console.log(line);
}
