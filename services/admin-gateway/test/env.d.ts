import type { Bindings } from "../src/env.ts";

declare global {
  namespace Cloudflare {
    interface Env extends Bindings {}
    // Types `exports.default` from "cloudflare:workers" (what `wrangler types` generates).
    interface GlobalProps {
      mainModule: typeof import("../src/index.ts");
    }
  }
}
