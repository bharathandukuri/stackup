import { resolve } from "node:path";
import tailwindcss from "@tailwindcss/vite";
import react from "@vitejs/plugin-react";
import { defineConfig, type Plugin } from "vite";
import { tanstackRouter } from "@tanstack/router-plugin/vite";

/**
 * `react-photo-editor` imports an unlayered Tailwind v3 preflight stylesheet
 * (`dist/index.css`) as a side effect of `usePhotoEditor`, which overrides Tailwind v4
 * `@layer utilities` across the app. Since we provide our own shadcn UI, drop that CSS.
 */
function stripReactPhotoEditorPreflight(): Plugin {
  return {
    name: "strip-react-photo-editor-css",
    enforce: "pre",
    load(id) {
      if (id.replace(/\\/g, "/").endsWith("react-photo-editor/dist/index.css")) {
        return "";
      }
      return null;
    },
  };
}

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    stripReactPhotoEditorPreflight(),
    tanstackRouter({ target: "react", autoCodeSplitting: true }),
    react(),
    tailwindcss(),
  ],
  resolve: {
    alias: {
      "@": resolve(import.meta.dirname, "./src"),
    },
  },
  server: {
    proxy: {
      "/api": {
        target: "http://localhost:8080",
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ""),
      },
    },
  },
});
