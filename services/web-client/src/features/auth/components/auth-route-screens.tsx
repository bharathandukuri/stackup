import { useState } from "react"
import { Link, useRouter } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  RefreshCwIcon,
  ShieldAlertIcon,
} from "lucide-react"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { Spinner } from "@/components/ui/spinner"
import {
  SessionVerificationError,
  clearSessionCaches,
} from "@/features/auth/hooks/use-auth-queries"
import { parseApiError } from "@/lib/api-error"
import { queryKeys } from "@/lib/query-keys"

/**
 * Pending UI shown while the router resolves initial session restoration.
 */
export function SessionCheckingScreen() {
  return (
    <div className="flex min-h-screen items-center justify-center gap-2 text-sm text-muted-foreground">
      <Spinner />
      <span>Checking session...</span>
    </div>
  )
}

/**
 * Root error fallback for unexpected failures during session restoration or route loading.
 */
export function SessionErrorScreen({ error }: { error: unknown }) {
  const router = useRouter()
  const [isRetrying, setIsRetrying] = useState(false)
  const isSessionError = error instanceof SessionVerificationError
  const parsed = parseApiError(isSessionError ? error.causeError : error)

  const handleRetry = async () => {
    setIsRetrying(true)
    try {
      const { queryClient } = router.options.context
      if (isSessionError) {
        await queryClient.resetQueries({ queryKey: queryKeys.auth.session })
      }
      await router.invalidate()
    } finally {
      setIsRetrying(false)
    }
  }

  const handleGoToLogin = async () => {
    const { queryClient } = router.options.context
    clearSessionCaches(queryClient)
    await router.navigate({ to: "/login", replace: true })
  }

  return (
    <div className="flex min-h-screen items-center justify-center px-4">
      <Card className="w-full max-w-sm">
        <CardHeader>
          <CardTitle className="flex items-center gap-2 text-base">
            <AlertCircleIcon className="size-4 text-destructive" />
            {isSessionError ? "Unable to verify session" : "Something went wrong"}
          </CardTitle>
          <CardDescription>{parsed.message}</CardDescription>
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
            onClick={() =>
              void (isSessionError
                ? handleGoToLogin()
                : router.navigate({ to: "/", replace: true }))
            }
          >
            {isSessionError ? "Login" : "Dashboard"}
          </Button>
        </CardContent>
      </Card>
    </div>
  )
}

/**
 * Shown when an authenticated user visits a route requiring higher privileges.
 */
export function AccessDeniedScreen() {
  return (
    <main className="flex min-h-screen items-center justify-center px-4 py-12">
      <Card className="w-full max-w-sm">
        <CardHeader className="text-center">
          <div className="mx-auto mb-2 flex size-12 items-center justify-center rounded-2xl bg-destructive/10 text-destructive ring-1 ring-destructive/20">
            <ShieldAlertIcon className="size-6" />
          </div>
          <CardTitle className="text-lg">Access denied</CardTitle>
          <CardDescription>
            You don&apos;t have permission to view this page.
          </CardDescription>
        </CardHeader>
        <CardContent>
          <Button
            size="lg"
            variant="outline"
            className="w-full"
            nativeButton={false}
            render={<Link to="/" />}
          >
            <ArrowLeftIcon />
            Back to Dashboard
          </Button>
        </CardContent>
      </Card>
    </main>
  )
}
