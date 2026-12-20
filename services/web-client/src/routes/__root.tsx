import { useState } from "react"
import { Outlet, createRootRoute, useNavigate } from "@tanstack/react-router"
import { AlertCircleIcon, RefreshCwIcon } from "lucide-react"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { Spinner } from "@/components/ui/spinner"
import { useAuth } from "@/features/auth/context/auth-context"

export const Route = createRootRoute({
  component: RootLayout,
})

function RootLayout() {
  const navigate = useNavigate()
  const { isInitializing, sessionError, retrySession, clearSessionError } =
    useAuth()
  const [isRetrying, setIsRetrying] = useState(false)

  if (isInitializing) {
    return (
      <div className="flex min-h-screen items-center justify-center gap-2 text-sm text-muted-foreground">
        <Spinner />
        <span>Checking session...</span>
      </div>
    )
  }

  if (sessionError) {
    const handleRetry = async () => {
      setIsRetrying(true)
      try {
        await retrySession()
      } finally {
        setIsRetrying(false)
      }
    }

    const handleGoToLogin = async () => {
      clearSessionError()
      await navigate({ to: "/login", replace: true })
    }

    return (
      <div className="flex min-h-screen items-center justify-center px-4">
        <Card className="w-full max-w-sm">
          <CardHeader>
            <CardTitle className="flex items-center gap-2 text-base">
              <AlertCircleIcon className="size-4 text-destructive" />
              Unable to verify session
            </CardTitle>
            <CardDescription>{sessionError.message}</CardDescription>
          </CardHeader>
          <CardContent className="flex gap-2">
            <Button
              type="button"
              className="flex-1"
              disabled={isRetrying}
              onClick={() => void handleRetry()}
            >
              {isRetrying ? <Spinner /> : <RefreshCwIcon />}
              Retry
            </Button>
            <Button
              type="button"
              variant="outline"
              onClick={() => void handleGoToLogin()}
            >
              Login
            </Button>
          </CardContent>
        </Card>
      </div>
    )
  }

  return <Outlet />
}
