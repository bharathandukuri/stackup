import { Outlet, createRootRouteWithContext } from "@tanstack/react-router"
import {
  SessionCheckingScreen,
  SessionErrorScreen,
} from "@/features/auth/components/auth-route-screens"
import type { AppRouterContext } from "@/lib/route-guards"

export const Route = createRootRouteWithContext<AppRouterContext>()({
  pendingComponent: SessionCheckingScreen,
  errorComponent: SessionErrorScreen,
  component: RootLayout,
})

function RootLayout() {
  return <Outlet />
}
