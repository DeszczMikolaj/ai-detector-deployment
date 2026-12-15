declare module "*/packages/design-system/scripts/lib/csp.mjs" {
  export function findCspViolations(html: string): { kind: string; line: number }[];
}
