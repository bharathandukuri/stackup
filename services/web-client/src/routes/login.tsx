import { useState } from "react"
import { Navigate, createFileRoute, useNavigate } from "@tanstack/react-router"
import { AlertCircleIcon, LockKeyholeIcon, LogInIcon, MailIcon } from "lucide-react"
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

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: loginSchema,
      onChange: loginSchema,
      onSubmit: loginSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      try {
        await login({
          email: value.email.trim(),
          password: value.password,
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
                            <a
                              href="#"
                              className="text-xs font-medium text-primary underline-offset-4 hover:underline"
                            >
                              Forgot password?
                            </a>
                          }
                        />
                      )}
                    </form.AppField>
                  </FieldGroup>
                </FieldSet>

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
