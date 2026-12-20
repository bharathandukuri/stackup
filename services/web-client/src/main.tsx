import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { RouterProvider, createRouter } from "@tanstack/react-router"
import { StrictMode } from "react"
import { createRoot } from "react-dom/client"

import { ThemeProvider } from "@/components/theme-provider"
import { BRAND } from "@/config/brand"
import { AuthProvider } from "@/features/auth/context/auth-context"
import { initCursorGlow } from "@/lib/cursor-glow"
import "./index.css"
import { routeTree } from "./routeTree.gen"

initCursorGlow()

const appRouter = createRouter({ routeTree })

declare module "@tanstack/react-router" {
  interface Register {
    router: typeof appRouter
  }
}

document.title = BRAND.name

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      retry: 1,
      refetchOnWindowFocus: false,
    },
  },
})

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <AuthProvider>
          <RouterProvider router={appRouter} />
        </AuthProvider>
      </ThemeProvider>
    </QueryClientProvider>
  </StrictMode>,
)
