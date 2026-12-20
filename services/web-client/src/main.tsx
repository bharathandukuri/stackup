import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { RouterProvider, createRouter } from "@tanstack/react-router"
import { StrictMode } from "react"
import { createRoot } from "react-dom/client"

import { ThemeProvider } from "@/components/theme-provider"
import { Toaster } from "@/components/ui/toast"
import { BRAND } from "@/config/brand"
import { AuthProvider } from "@/features/auth/context/auth-context"
import { initCursorGlow } from "@/lib/cursor-glow"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"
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

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <ThemeProvider>
        <Toaster>
          <AuthProvider>
            <RouterProvider router={appRouter} />
          </AuthProvider>
        </Toaster>
      </ThemeProvider>
    </QueryClientProvider>
  </StrictMode>,
)
