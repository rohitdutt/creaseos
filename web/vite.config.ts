import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";

// In development the API runs on :8080; in production Caddy serves both from one origin.
export default defineConfig({
  plugins: [react()],
  server: { port: 5173, proxy: { "/api": { target: "http://localhost:8080", changeOrigin: true } } },
});
