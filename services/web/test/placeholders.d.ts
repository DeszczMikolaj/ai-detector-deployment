declare module "*/scripts/lib/placeholders.mjs" {
  export const PLACEHOLDER: string;
  export function findPlaceholders(source: string): number[];
  export function formatWarning(file: string, line: number, ci: boolean): string;
}
