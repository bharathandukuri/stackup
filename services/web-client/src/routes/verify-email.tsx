import { useEffect, useState } from "react"
import { Link, createFileRoute } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowRightIcon,
  CheckCircle2Icon,
} from "lucide-react"
import { BrandMark } from "@/components/brand/brand"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { Spinner } from "@/components/ui/spinner"
import { verifyEmailApi } from "@/features/auth/api/auth-api"
import { AuthFooter } from "@/features/auth/components/auth-footer"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { readPendingAuthRedirect, sanitizeRedirect } from "@/lib/redirect"

export const Route = createFileRoute("/verify-email")({
  validateSearch: (
    search: Record<string, unknown>,
  ): { token: string; redirect?: string } => {
    const redirect =
      typeof search.redirect === "string"
        ? sanitizeRedirect(search.redirect)
        : undefined
    return {
      token: typeof search.token === "string" ? search.token : "",
      ...(redirect && redirect !== "/" ? { redirect } : {}),
    }
  },
  component: VerifyEmailPage,
})

// Single-flight cache prevents React StrictMode double-mount from consuming a one-time token twice.
const inFlightVerifications = new Map<string, Promise<void>>()

function verifyOnce(token: string): Promise<void> {
  const existing = inFlightVerifications.get(token)
  if (existing) {
    return existing
  }
  const promise = verifyEmailApi({ token })
  inFlightVerifications.set(token, promise)
  return promise
}

type VerificationState =
  | { status: "verifying" }
  | { status: "verified" }
  | { status: "error"; message: string }

function VerifyEmailPage() {
  const { token, redirect } = Route.useSearch()
  const effectiveRedirect = redirect ?? readPendingAuthRedirect()
  const trimmedToken = token.trim()

  const [state, setState] = useState<VerificationState>(() =>
    trimmedToken
      ? { status: "verifying" }
      : {
          status: "error",
          message: "This verification link is missing a token or is malformed.",
        },
  )

  useEffect(() => {
    if (!trimmedToken) {
      return
    }

    let cancelled = false
    verifyOnce(trimmedToken)
      .then(() => {
        if (!cancelled) {
          setState({ status: "verified" })
        }
      })
      .catch((error: unknown) => {
        if (cancelled) {
          return
        }
        const parsed = parseApiError(error)
        const message =
          parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
          parsed.status === 429
            ? formatRateLimitMessage(parsed)
            : parsed.message
        setState({ status: "error", message })
      })

    return () => {
      cancelled = true
    }
  }, [trimmedToken])

  return (
    <main className="flex min-h-screen items-center justify-center px-4 py-12">
      <div className="w-full max-w-sm space-y-6">
        <div className="flex justify-center">
          <BrandMark layout="horizontal" showTagline={false} size="md" />
        </div>

        <Card>
          {state.status === "verifying" && (
            <CardHeader className="text-center">
              <div className="mx-auto mb-2 flex size-12 items-center justify-center rounded-2xl bg-primary/10 text-primary ring-1 ring-primary/20">
                <Spinner className="size-5" />
              </div>
              <CardTitle className="text-lg">Verifying your email</CardTitle>
              <CardDescription>
                Please wait while we confirm your verification link.
              </CardDescription>
            </CardHeader>
          )}

          {state.status === "verified" && (
            <>
              <CardHeader className="text-center">
                <div className="mx-auto mb-2 flex size-12 items-center justify-center rounded-2xl bg-primary/10 text-primary ring-1 ring-primary/20">
                  <CheckCircle2Icon className="size-6" />
                </div>
                <CardTitle className="text-lg">Email verified</CardTitle>
                <CardDescription>
                  Your email address has been confirmed. You can now sign in to
                  your account.
                </CardDescription>
              </CardHeader>
              <CardContent>
                <Button
                  size="lg"
                  className="w-full"
                  nativeButton={false}
                  render={
                    <Link
                      to="/login"
                      search={
                        (effectiveRedirect
                          ? { redirect: effectiveRedirect }
                          : undefined) as never
                      }
                    />
                  }
                >
                  Continue to Login
                  <ArrowRightIcon />
                </Button>
              </CardContent>
            </>
          )}

          {state.status === "error" && (
            <>
              <CardHeader className="text-center">
                <div className="mx-auto mb-2 flex size-12 items-center justify-center rounded-2xl bg-destructive/10 text-destructive ring-1 ring-destructive/20">
                  <AlertCircleIcon className="size-6" />
                </div>
                <CardTitle className="text-lg">Verification failed</CardTitle>
                <CardDescription>{state.message}</CardDescription>
              </CardHeader>
              <CardContent>
                <Button
                  size="lg"
                  variant="outline"
                  className="w-full"
                  nativeButton={false}
                  render={
                    <Link
                      to="/login"
                      search={
                        (effectiveRedirect
                          ? { redirect: effectiveRedirect }
                          : undefined) as never
                      }
                    />
                  }
                >
                  Go to Login
                </Button>
              </CardContent>
            </>
          )}
        </Card>

        <AuthFooter
          prompt="Need a new account?"
          actionLabel="Create an account"
          actionTo="/register"
          actionSearch={
            effectiveRedirect ? { redirect: effectiveRedirect } : undefined
          }
        />
      </div>
    </main>
  )
}
