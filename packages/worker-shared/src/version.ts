/** Response header with the deployed commit; the CI smoke test waits for it. */
export const APP_VERSION_HEADER = "X-App-Version";

/**
 * The first 12 characters of the deployed commit, set by CI as the version tag, or null.
 * Local runs, previews and versions created in the dashboard (a secret change) have no such tag.
 */
export function appVersion(metadata: { tag?: string } | undefined): string | null {
  const tag = metadata?.tag ?? "";
  return /^[0-9a-f]{12}$/.test(tag) ? tag : null;
}
