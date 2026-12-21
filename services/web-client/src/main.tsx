import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { RouterProvider, createRouter } from "@tanstack/react-router"
import { StrictMode } from "react"
import { createRoot } from "react-dom/client"

import { ThemeProvider } from "@/components/theme-provider"
import { Toaster } from "@/components/ui/toast"
import { BRAND } from "@/config/brand"
import {
  SessionCheckingScreen,
  SessionErrorScreen,
} from "@/features/auth/components/auth-route-screens"
import { AuthProvider } from "@/features/auth/context/auth-context"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"
import { initCursorGlow } from "@/lib/cursor-glow"
import "./index.css"
import { routeTree } from "./routeTree.gen"

initCursorGlow()

document.title = BRAND.name

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      retry: (failureCount, error) => {
        const parsed = parseApiError(error)
        if (
          parsed.status === 401 ||
          parsed.status === 403 ||
          parsed.status === 429 ||
          parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED
        ) {
          return false
        }
        return failureCount < 1
      },
      refetchOnWindowFocus: false,
    },
  },
})

const appRouter = createRouter({
  routeTree,
  context: { queryClient },
  defaultPendingComponent: SessionCheckingScreen,
  defaultPendingMs: 100,
  defaultPendingMinMs: 200,
  defaultErrorComponent: SessionErrorScreen,
})

declare module "@tanstack/react-router" {
  interface Register {
    router: typeof appRouter
  }
}

function handleUnauthorized() {
  void appRouter.invalidate()
}

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <AuthProvider onUnauthorized={handleUnauthorized}>
          <RouterProvider router={appRouter} />
        </AuthProvider>
        <Toaster />
      </ThemeProvider>
    </QueryClientProvider>
  </StrictMode>,
)
