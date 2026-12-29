// npm run demo: the client panel with sample results, for the interpretation test (P14,
// docs/research/p14-test-interpretacji.md). Local only: no network, no secrets, and the
// evaluation service is the stand-in from e2e/, which ignores what the text says.
import { mkdirSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { startLocalStack } from "../e2e/local-stack.ts";

const WEB_PORT = 8793;
const MOCK_PORT = 8794;
const OUTPUT_DIR = fileURLToPath(new URL("../.demo/", import.meta.url));
const LOG_FILE = `${OUTPUT_DIR}worker.log`;

mkdirSync(OUTPUT_DIR, { recursive: true });
console.log("Uruchamiam panel w trybie demonstracyjnym…");
const stop = await startLocalStack({ webPort: WEB_PORT, mockPort: MOCK_PORT, logFile: LOG_FILE, vars: { DEMO_MODE: "true" } });

console.log(`
  TRYB DEMONSTRACYJNY — wyniki są przykładowe, tekst nie jest naprawdę oceniany.

  Adres:      http://127.0.0.1:${String(WEB_PORT)}
  Teksty:     services/web/demo/przypadek-1.txt … przypadek-5.txt (wklej cały plik)
  Scenariusz: docs/research/p14-test-interpretacji.md
  Log:        services/web/.demo/worker.log (bez treści tekstów)

  Limit:      10 ocen na minutę. Koniec: Ctrl+C.
`);

let stopping = false;
for (const signal of ["SIGINT", "SIGTERM"] as const) {
  process.on(signal, () => {
    if (stopping) return;
    stopping = true;
    console.log("Zatrzymuję tryb demonstracyjny.");
    void stop().then(() => process.exit(0));
  });
}
