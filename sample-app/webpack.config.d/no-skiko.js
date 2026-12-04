// DOM-first sample-app does not use Skiko or Compose UI Canvas at runtime.
// In production builds, Kotlin/Wasm DCE removes all Skia calls leaving only the unused
// `./skiko.mjs` import inherited via `:semantic-core`'s compile-time `compose.ui` API.
// Aliasing `./skiko.mjs` in production omits the 8.2 MB `skiko.wasm` runtime while leaving
// non-DCE development/Karma test bundles untouched.
if (config.mode === "production") {
  const os = require("os");
  const path = require("path");
  const fs = require("fs");

  const stubPath = path.join(os.tmpdir(), "compose-semantic-web-skiko-noop-stub.mjs");
  fs.writeFileSync(
    stubPath,
    "export const skikoApi = new Proxy({}, { get: () => () => {} });\n" +
      "export const awaitSkiko = Promise.resolve(skikoApi);\n" +
      "export default skikoApi;\n",
    "utf8"
  );

  config.resolve = config.resolve || {};
  config.resolve.alias = Object.assign({}, config.resolve.alias, {
    "./skiko.mjs": stubPath,
  });
}
