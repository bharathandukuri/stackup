import { resolve } from "node:path"
import react from "@vitejs/plugin-react"
import { defineConfig, type Plugin } from "vitest/config"

function stripReactPhotoEditorPreflight(): Plugin {
  return {
    name: "strip-react-photo-editor-css",
    enforce: "pre",
    load(id) {
      if (id.replace(/\\/g, "/").endsWith("react-photo-editor/dist/index.css")) {
        return ""
      }
      return null
    },
  }
}

export default defineConfig({
  plugins: [stripReactPhotoEditorPreflight(), react()],
  resolve: {
    alias: {
      "@": resolve(import.meta.dirname, "./src"),
    },
  },
  test: {
    environment: "jsdom",
    globals: false,
    setupFiles: ["./src/test/setup.ts"],
    testTimeout: 15000,
    server: {
      deps: {
        inline: ["react-photo-editor"],
      },
    },
  },
})
