import { defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      "/api": "http://localhost:8080",
      "/actuator": "http://localhost:8080",
      "/login": "http://localhost:8080",
      "/logout": "http://localhost:8080",
      "/oauth2": "http://localhost:8080",
    },
  },
  test: {
    environment: "jsdom",
    include: ["src/**/*.test.ts", "src/**/*.test.tsx"],
    setupFiles: ["src/test/setup.tsx"],
    testTimeout: 15000,
    coverage: {
      provider: "v8",
      reporter: ["text", "text-summary", "json-summary", "lcov"],
      include: ["src/**/*.{ts,tsx}"],
      exclude: [
        "src/vite-env.d.ts",
        "src/main.tsx",
        "src/**/*.test.ts",
        "src/**/*.test.tsx",
        "src/test/**",
      ],
      thresholds: {
        lines: 95,
        statements: 95,
        functions: 95,
        branches: 95,
        // Feature-scoped gates so global % cannot hide uncovered badges code.
        "src/lib/badges/**": {
          lines: 95,
          statements: 95,
          functions: 95,
          branches: 90,
        },
        "src/components/badges/**": {
          lines: 95,
          statements: 95,
          functions: 95,
          branches: 95,
        },
        "src/pages/BadgesPage.tsx": {
          lines: 95,
          statements: 95,
          functions: 95,
          branches: 80,
        },
        "src/pages/GitHubAccessPage.tsx": {
          lines: 90,
          statements: 90,
          functions: 90,
          branches: 80,
        },
      },
    },
  },
});
