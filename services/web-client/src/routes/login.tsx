import { useState } from "react"
import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  BanIcon,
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
import {
  TurnstileWidget,
  useTurnstileCaptcha,
} from "@/features/auth/components/turnstile-widget"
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
import {
  clearPendingAuthRedirect,
  parseRedirectLocation,
  readPendingAuthRedirect,
  sanitizeRedirect,
} from "@/lib/redirect"
import { redirectIfAuthenticatedBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/login")({
  validateSearch: (search: Record<string, unknown>): { redirect?: string } => {
    const redirect =
      typeof search.redirect === "string"
        ? sanitizeRedirect(search.redirect)
        : undefined
    return redirect && redirect !== "/" ? { redirect } : {}
  },
  beforeLoad: ({ context, search }) =>
    redirectIfAuthenticatedBeforeLoad(context.queryClient, search.redirect),
  component: LoginPage,
})

const DEFAULT_VALUES: LoginFormValues = {
  email: "",
  password: "",
}

function LoginPage() {
  const { redirect } = Route.useSearch()
  const effectiveRedirect = redirect ?? readPendingAuthRedirect()
  const navigate = useNavigate()
  const { login } = useAuth()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [unverifiedEmail, setUnverifiedEmail] = useState<string | null>(null)
  const [isAccountDisabled, setIsAccountDisabled] = useState(false)
  const [captchaRequired, setCaptchaRequired] = useState(false)
  const captcha = useTurnstileCaptcha()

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
      setIsAccountDisabled(false)
      if (captchaRequired && captcha.enabled && !captcha.token) {
        setSubmitError("Please complete the security verification check.")
        return
      }
      const trimmedEmail = value.email.trim()
      try {
        const loggedInUser = await login({
          email: trimmedEmail,
          password: value.password,
          captchaToken: captchaRequired ? (captcha.token ?? undefined) : undefined,
        })
        setCaptchaRequired(false)
        if (loggedInUser.mustChangePassword) {
          notify.info("Password update required", {
            description: "Please replace the default password to continue.",
          })
          await navigate({
            to: "/change-password",
            search: effectiveRedirect ? { redirect: effectiveRedirect } : undefined,
            replace: true,
          })
          return
        }

        clearPendingAuthRedirect()
        notify.success("Welcome back", {
          description: "Signed in to your account.",
        })
        const target = parseRedirectLocation(effectiveRedirect)
        await navigate({
          to: target.pathname as "/",
          ...(target.search ? { search: target.search as never } : {}),
          ...(target.hash ? { hash: target.hash } : {}),
          replace: true,
        })
      } catch (error) {
        const parsed = parseApiError(error)
        const shouldRequireCaptcha = Boolean(parsed.captchaRequired)
        if (shouldRequireCaptcha) {
          setCaptchaRequired(true)
        }
        if (captchaRequired || shouldRequireCaptcha) {
          captcha.reset()
        }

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
          setIsAccountDisabled(true)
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

                {isAccountDisabled && (
                  <div
                    role="alert"
                    className="flex items-start gap-2.5 rounded-2xl border border-destructive/30 bg-destructive/5 p-4 text-left"
                  >
                    <BanIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
                    <div className="space-y-1">
                      <p className="text-sm font-medium leading-none text-foreground">
                        Account disabled
                      </p>
                      <p className="text-xs leading-relaxed text-muted-foreground">
                        Your account has been deactivated by an administrator.
                        Contact your platform administrator or organization
                        support to restore access.
                      </p>
                    </div>
                  </div>
                )}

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

                {captchaRequired && captcha.enabled && (
                  <TurnstileWidget
                    enabled={captcha.enabled}
                    siteKey={captcha.siteKey}
                    action="login"
                    resetCounter={captcha.resetCounter}
                    onTokenChange={captcha.setToken}
                  />
                )}

                <form.SubmitButton
                  size="lg"
                  className="w-full"
                  disabled={captchaRequired && captcha.enabled && !captcha.token}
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
          actionSearch={effectiveRedirect ? { redirect: effectiveRedirect } : undefined}
        />
      </div>
    </main>
  )
}
