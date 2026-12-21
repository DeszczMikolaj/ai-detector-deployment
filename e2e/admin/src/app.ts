// Starts the packaged admin-api (jar) with the fake,demo profile on a random port and collects its log.
import type { ChildProcess } from "node:child_process";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { createWriteStream, mkdirSync, readdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const TARGET = fileURLToPath(new URL("../../../services/admin-api/target/", import.meta.url));
const STARTUP_TIMEOUT_MS = 60_000;

export interface App {
  readonly baseURL: string;
  /** Random password of the demo account admin, printed at startup (security.DemoLogin). */
  readonly password: string;
  /** Everything the application has printed so far (JSON lines in the production ECS format). */
  log(): string;
  stop(): Promise<void>;
}

function jarPath(): string {
  if (process.env.ADMIN_JAR) return process.env.ADMIN_JAR;
  let files: string[] = [];
  try {
    files = readdirSync(TARGET);
  } catch {
    // reported below
  }
  const jar = files.find((name) => /^admin-api-.*\.jar$/.test(name));
  if (jar === undefined) {
    throw new Error("admin-api jar not found. Build it first: bash scripts/sync-admin-css.sh && ./mvnw -DskipTests package");
  }
  return join(TARGET, jar);
}

function javaPath(): string {
  return process.env.JAVA_HOME ? join(process.env.JAVA_HOME, "bin", "java") : "java";
}

async function stop(child: ChildProcess): Promise<void> {
  if (child.exitCode !== null || child.signalCode !== null) return;
  const closed = once(child, "close");
  child.kill();
  await closed;
}

/** @param extraArgs additional Spring Boot arguments, e.g. a feature flag for one test */
export async function startApp(logFile: string, extraArgs: readonly string[] = []): Promise<App> {
  mkdirSync(dirname(logFile), { recursive: true });
  const child = spawn(
    javaPath(),
    [
      "-XX:TieredStopAtLevel=1",
      "-jar",
      jarPath(),
      "--spring.profiles.active=fake,demo",
      "--server.address=127.0.0.1",
      // The system picks a free port; it is read from the startup log line below.
      "--server.port=0",
      // The demo profile prints plain text; the log guards should read what production writes.
      "--logging.structured.format.console=ecs",
      // Every poll moves the fake run by one step, so a scenario takes seconds.
      "--detector.fake.run-tick-every=1",
      ...extraArgs,
    ],
    { stdio: ["ignore", "pipe", "pipe"] },
  );

  let output = "";
  const file = createWriteStream(logFile);
  for (const stream of [child.stdout, child.stderr]) {
    stream.setEncoding("utf8");
    stream.on("data", (chunk: string) => {
      output += chunk;
      file.write(chunk);
    });
  }

  const deadline = Date.now() + STARTUP_TIMEOUT_MS;
  try {
    for (;;) {
      const port = /Tomcat started on port (\d+)/.exec(output)?.[1];
      const password = /konto admin z hasłem ([\w-]+)/.exec(output)?.[1];
      if (port !== undefined && password !== undefined) {
        // localhost, not 127.0.0.1: the session cookie is Secure and clients accept it over http only there.
        const baseURL = `http://localhost:${port}`;
        const health = await fetch(`${baseURL}/actuator/health/readiness`).catch(() => undefined);
        if (health?.ok) {
          return {
            baseURL,
            password,
            log: () => output,
            stop: async () => {
              await stop(child);
              file.end();
            },
          };
        }
      }
      if (child.exitCode !== null) throw new Error(`admin-api exited with ${String(child.exitCode)}`);
      if (Date.now() > deadline) throw new Error(`admin-api not ready in ${String(STARTUP_TIMEOUT_MS / 1000)} s`);
      await new Promise((resolve) => setTimeout(resolve, 100));
    }
  } catch (error) {
    await stop(child);
    throw new Error(`${String(error)}; log: ${logFile}\n${output.slice(-2000)}`, { cause: error });
  }
}
