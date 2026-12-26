import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwind from "@tailwindcss/vite";
export default defineConfig({
  plugins: [react(), tailwind()],
  build: {
    rollupOptions: {
      output: {
        manualChunks: {
          charts: ["recharts"],
          motion: ["framer-motion"],
          react: ["react", "react-dom", "react-router-dom"],
        },
      },
    },
  },
  server: {
    proxy: {
      "/api": process.env.DEV_BACKEND_URL || "http://localhost:8080",
      "/ws": {
        target: (
          process.env.DEV_BACKEND_URL || "http://localhost:8080"
        ).replace("http", "ws"),
        ws: true,
      },
    },
  },
});
