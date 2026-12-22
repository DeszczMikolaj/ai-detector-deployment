declare module "*/scripts/lib/placeholders.mjs" {
  export interface Placeholder {
    line: number;
    count: number;
    section: string;
    page: string;
  }
  export const PLACEHOLDER: string;
  export const SECTION_PAGES: Record<string, string>;
  export function findPlaceholders(source: string): Placeholder[];
  export function summarize(found: Placeholder[]): { total: number; pages: Record<string, number> };
  export function formatWarning(file: string, item: Placeholder, total: number, ci: boolean): string;
}
