declare module "*/scripts/wait-for-version.mjs" {
  export interface WaitOptions {
    fetch?: (url: string, init?: RequestInit) => Promise<Response>;
    sleep?: (ms: number) => Promise<unknown>;
    now?: () => number;
    deadlineMs?: number;
    intervalMs?: number;
    consecutive?: number;
  }
  export function waitForVersion(url: string, expected: string, options?: WaitOptions): Promise<{ ok: boolean; attempts: number; last: string }>;
}
