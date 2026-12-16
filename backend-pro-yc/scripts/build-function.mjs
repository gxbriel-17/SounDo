import { mkdir, writeFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { build } from "esbuild";

const deployDir = new URL("../deploy/", import.meta.url);
await mkdir(deployDir, { recursive: true });
await build({
  entryPoints: [fileURLToPath(new URL("../index.js", import.meta.url))],
  bundle: true,
  platform: "node",
  target: "node22",
  format: "cjs",
  minify: true,
  external: ["@yandex-cloud/nodejs-sdk/dist/token-service/metadata-token-service"],
  legalComments: "none",
  outfile: fileURLToPath(new URL("../deploy/index.js", import.meta.url)),
});
await writeFile(
  new URL("../deploy/package.json", import.meta.url),
  JSON.stringify({ name: "soundo-pro-yc-function", private: true }, null, 2) + "\n",
);
