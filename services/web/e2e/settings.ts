// Shared settings of the Z04 end-to-end run. Ports differ from `npm run dev` (8787),
// so a running dev server does not collide with the tests.
import { fileURLToPath } from "node:url";

export const WEB_DIR = fileURLToPath(new URL("..", import.meta.url));
export const OUTPUT_DIR = fileURLToPath(new URL("../.e2e/", import.meta.url));
/** Everything wrangler dev prints, including the Worker's JSON logs (WN-10 test). */
export const WORKER_LOG = `${OUTPUT_DIR}worker.log`;

export const WEB_PORT = 8791;
export const MOCK_PORT = 8792;
export const BASE_URL = `http://127.0.0.1:${String(WEB_PORT)}`;
export const MOCK_URL = `http://127.0.0.1:${String(MOCK_PORT)}/evaluate`;
/** Obvious dummy (no real secret exists for local runs). */
export const ORIGIN_VERIFY = "example-e2e-origin-verify";
