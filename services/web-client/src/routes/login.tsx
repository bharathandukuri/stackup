import { useState } from "react"
import { Link, Navigate, createFileRoute, useNavigate } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  LockKeyholeIcon,
  LogInIcon,
  MailIcon,
  MailWarningIcon,
} from "lucide-react"
import { BrandMark } from "@/components/brand/brand"
import { useAppForm } from "@/components/form"
import { Alert, AlertDescription } from "@/components/ui/alert"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { FieldGroup, FieldSet } from "@/components/ui/field"
import { AuthFooter } from "@/features/auth/components/auth-footer"
import { ResendVerificationAction } from "@/features/auth/components/resend-verification-action"
import { useAuth } from "@/features/auth/context/auth-context"
import {
  loginSchema,
  type LoginFormValues,
} from "@/features/auth/schemas/auth-schemas"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

export const Route = createFileRoute("/login")({
  component: LoginPage,
})

const DEFAULT_VALUES: LoginFormValues = {
  email: "",
  password: "",
}

function LoginPage() {
  const navigate = useNavigate()
  const { isAuthenticated, login } = useAuth()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [unverifiedEmail, setUnverifiedEmail] = useState<string | null>(null)

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: loginSchema,
      onChange: loginSchema,
      onSubmit: loginSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      setUnverifiedEmail(null)
      const trimmedEmail = value.email.trim()
      try {
        await login({
          email: trimmedEmail,
          password: value.password,
        })
        notify.success("Welcome back", {
          description: "Signed in to your account.",
        })
        await navigate({ to: "/", replace: true })
      } catch (error) {
        const parsed = parseApiError(error)

        if (parsed.code === API_ERROR_CODES.VALIDATION_ERROR && parsed.fieldErrors) {
          for (const fieldName of ["email", "password"] as const) {
            const fieldError = parsed.fieldErrors[fieldName]
            if (fieldError) {
              form.setFieldMeta(fieldName, (prev) => ({
                ...prev,
                isTouched: true,
                errorMap: { ...prev.errorMap, onChange: fieldError },
              }))
            }
          }
          return
        }

        if (parsed.code === API_ERROR_CODES.EMAIL_NOT_VERIFIED) {
          setUnverifiedEmail(trimmedEmail)
          return
        }

        if (parsed.code === API_ERROR_CODES.ACCOUNT_DISABLED) {
          setSubmitError(
            "Your account is disabled. Please contact an administrator.",
          )
          return
        }

        if (parsed.code === API_ERROR_CODES.INVALID_CREDENTIALS) {
          setSubmitError("Invalid email or password.")
          return
        }

        if (
          parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
          parsed.status === 429
        ) {
          setSubmitError(formatRateLimitMessage(parsed))
          return
        }

        if (
          parsed.code === API_ERROR_CODES.SERVICE_UNAVAILABLE ||
          parsed.status === 503
        ) {
          setSubmitError(
            "Authentication service is temporarily unavailable. Please try again shortly.",
          )
          return
        }

        setSubmitError(parsed.message)
      }
    },
  })

  if (isAuthenticated) {
    return <Navigate to="/" replace />
  }

  return (
    <main className="flex min-h-screen items-center justify-center px-4 py-12">
      <div className="w-full max-w-sm space-y-6">
        <div className="flex justify-center">
          <BrandMark layout="horizontal" showTagline={false} size="md" />
        </div>

        <Card>
          <CardHeader>
            <CardTitle className="text-lg">Login</CardTitle>
            <CardDescription>
              Sign in with your email and password to continue.
            </CardDescription>
          </CardHeader>

          <CardContent>
            <form.AppForm>
              <form
                noValidate
                className="space-y-6"
                onSubmit={(event) => {
                  event.preventDefault()
                  event.stopPropagation()
                  void form.handleSubmit()
                }}
              >
                <FieldSet>
                  <FieldGroup className="gap-4">
                    <form.AppField name="email">
                      {(field) => (
                        <field.Input
                          type="email"
                          label="Email"
                          placeholder="you@example.com"
                          autoComplete="email"
                          startAddon={<MailIcon />}
                        />
                      )}
                    </form.AppField>

                    <form.AppField name="password">
                      {(field) => (
                        <field.Input
                          type="password"
                          label="Password"
                          placeholder="Enter your password"
                          autoComplete="current-password"
                          startAddon={<LockKeyholeIcon />}
                          labelAction={
                            <Link
                              to="/forgot-password"
                              className="text-xs font-medium text-primary underline-offset-4 hover:underline"
                            >
                              Forgot password?
                            </Link>
                          }
                        />
                      )}
                    </form.AppField>
                  </FieldGroup>
                </FieldSet>

                {unverifiedEmail && (
                  <div
                    role="status"
                    className="space-y-3 rounded-2xl border border-primary/25 bg-primary/5 p-4 text-left"
                  >
                    <div className="flex items-start gap-2.5">
                      <MailWarningIcon className="mt-0.5 size-4 shrink-0 text-primary" />
                      <div className="space-y-1">
                        <p className="text-sm font-medium leading-none text-foreground">
                          Verify your email to sign in
                        </p>
                        <p className="text-xs leading-relaxed text-muted-foreground">
                          Confirm{" "}
                          <span className="font-medium text-foreground">
                            {unverifiedEmail}
                          </span>{" "}
                          with the link we sent before logging in.
                        </p>
                      </div>
                    </div>

                    <ResendVerificationAction
                      email={unverifiedEmail}
                      size="sm"
                      className="w-full"
                    />
                  </div>
                )}

                {submitError && (
                  <Alert variant="destructive">
                    <AlertCircleIcon />
                    <AlertDescription>{submitError}</AlertDescription>
                  </Alert>
                )}

                <form.SubmitButton
                  size="lg"
                  className="w-full"
                  loadingLabel="Signing in..."
                >
                  <LogInIcon />
                  Login
                </form.SubmitButton>
              </form>
            </form.AppForm>
          </CardContent>
        </Card>

        <AuthFooter
          prompt="Don't have an account?"
          actionLabel="Create an account"
          actionTo="/register"
        />
      </div>
    </main>
  )
}
