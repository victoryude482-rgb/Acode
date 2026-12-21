import fs from "node:fs";
import path from "node:path";
import { createRequire } from "node:module";
import { fileURLToPath } from "node:url";
import { configDefaults, defineConfig } from "vitest/config";

const require = createRequire(import.meta.url);
const htmlTagJsxLoader = require("./dev/custom-loaders/html-tag-jsx-loader.js");
const srcDir = fileURLToPath(new URL("./src", import.meta.url));

// Acode's app source uses html-tag-js JSX inside ordinary .js files. Rspack
// handles this with the custom loader in rspack.config.js; Vitest uses Vite,
// so install the same transform before Vite's import-analysis parser runs.
function acodeHtmlTagJsx() {
  return {
    name: "acode-html-tag-jsx",
    enforce: "pre",
    async transform(code, id) {
      const filename = id.split("?")[0];
      if (!filename.startsWith(srcDir + path.sep)) return null;
      if (!/\\.(?:m?js|tsx?)$/.test(filename)) return null;

      // Native bridge/platform TypeScript is deliberately plain TypeScript,
      // matching the native/platforms rule in rspack.config.js.
      if (/[/\\]src[/\\](?:native|platforms)[/\\]/.test(filename)) return null;

      return await new Promise((resolve, reject) => {
        const callback = (error, transformedCode, map) => {
          if (error) reject(error);
          else resolve({ code: transformedCode, map });
        };
        htmlTagJsxLoader.call(
          {
            async: () => callback,
            cacheable() {},
            resourcePath: filename,
          },
          code,
        );
      });
    },
  };
}

const srcAliases = fs
  .readdirSync(srcDir, { withFileTypes: true })
  .filter((entry) => entry.isDirectory())
  .map((entry) => ({
    find: new RegExp(`^${entry.name}(?:/(.*))?$`),
    replacement: `${path.join(srcDir, entry.name)}/$1`,
  }));

export default defineConfig({
  plugins: [acodeHtmlTagJsx()],
  resolve: {
    alias: srcAliases,
  },
  test: {
    // Vitest unit tests live ONLY under `tests/`.
    // `src/test/` is Acode's in-app runtime test harness: it runs on-device
    // inside the WebView (launched from the app commands) and depends on
    // Bridge/editorManager globals, so it must never be collected here.
    include: ["tests/**/*.test.{js,ts}"],
    setupFiles: ["tests/setup.js"],
    exclude: [
      ...configDefaults.exclude,
      "src/test/**",
      "platforms/**",
    ],
  },
});
