import { useState } from "react"
import { Link, createFileRoute } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowRightIcon,
  LockKeyholeIcon,
  MailCheckIcon,
  MailIcon,
  UserIcon,
  UserPlusIcon,
} from "lucide-react"
import { BrandMark } from "@/components/brand/brand"
import { useAppForm } from "@/components/form"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { FieldGroup, FieldSet } from "@/components/ui/field"
import { Separator } from "@/components/ui/separator"
import { AuthFooter } from "@/features/auth/components/auth-footer"
import { HoneypotField } from "@/features/auth/components/honeypot-field"
import { ResendVerificationAction } from "@/features/auth/components/resend-verification-action"
import {
  TurnstileWidget,
  useTurnstileCaptcha,
} from "@/features/auth/components/turnstile-widget"
import { useAuth } from "@/features/auth/context/auth-context"
import {
  registerSchema,
  type RegisterFormValues,
} from "@/features/auth/schemas/auth-schemas"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import {
  savePendingAuthRedirect,
  sanitizeRedirect,
} from "@/lib/redirect"
import { redirectIfAuthenticatedBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/register")({
  validateSearch: (search: Record<string, unknown>): { redirect?: string } => {
    const redirect =
      typeof search.redirect === "string"
        ? sanitizeRedirect(search.redirect)
        : undefined
    return redirect && redirect !== "/" ? { redirect } : {}
  },
  beforeLoad: ({ context, search }) =>
    redirectIfAuthenticatedBeforeLoad(context.queryClient, search.redirect),
  component: RegisterPage,
})

const DEFAULT_VALUES: RegisterFormValues = {
  fullName: "",
  email: "",
  password: "",
  confirmPassword: "",
}

function RegisterPage() {
  const { redirect } = Route.useSearch()
  const { register } = useAuth()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [pendingVerification, setPendingVerification] = useState<string | null>(
    null,
  )
  const [honeypot, setHoneypot] = useState("")
  const captcha = useTurnstileCaptcha()

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: registerSchema,
      onChange: registerSchema,
      onSubmit: registerSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      if (captcha.enabled && !captcha.token) {
        setSubmitError("Please complete the security verification check.")
        return
      }
      try {
        const res = await register({
          fullName: value.fullName.trim(),
          email: value.email.trim(),
          password: value.password,
          website: honeypot || undefined,
          captchaToken: captcha.token ?? undefined,
        })
        captcha.reset()
        if (redirect) {
          savePendingAuthRedirect(redirect)
        }
        setPendingVerification(res.user.email)
      } catch (error) {
        captcha.reset()
        const parsed = parseApiError(error)

        if (parsed.code === API_ERROR_CODES.EMAIL_ALREADY_EXISTS) {
          form.setFieldMeta("email", (prev) => ({
            ...prev,
            isTouched: true,
            errorMap: {
              ...prev.errorMap,
              onChange: parsed.message,
            },
          }))
          return
        }

        if (parsed.code === API_ERROR_CODES.VALIDATION_ERROR && parsed.fieldErrors) {
          for (const fieldName of ["fullName", "email", "password"] as const) {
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
            "Registration service is temporarily unavailable. Please try again shortly.",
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

        {pendingVerification ? (
          <Card>
            <CardHeader className="text-center">
              <div className="mx-auto mb-2 flex size-12 items-center justify-center rounded-2xl bg-primary/10 text-primary ring-1 ring-primary/20">
                <MailCheckIcon className="size-6" />
              </div>
              <CardTitle className="text-lg">Check your inbox</CardTitle>
              <CardDescription>
                We sent a verification link to confirm your account.
              </CardDescription>
            </CardHeader>

            <CardContent className="space-y-5">
              <div className="flex items-center justify-center gap-2 rounded-xl border border-border/70 bg-muted/40 px-3 py-2 text-sm font-medium text-foreground">
                <MailIcon className="size-4 shrink-0 text-muted-foreground" />
                <span className="truncate">{pendingVerification}</span>
              </div>

              <p className="text-center text-xs leading-relaxed text-muted-foreground">
                Open the link in that email to activate your account before
                signing in. Didn&apos;t see it? Check your spam folder.
              </p>

              <Button
                size="lg"
                className="w-full"
                nativeButton={false}
                render={
                  <Link
                    to="/login"
                    search={(redirect ? { redirect } : undefined) as never}
                  />
                }
              >
                Continue to Login
                <ArrowRightIcon />
              </Button>

              <Separator className="bg-border/60" />

              <div className="space-y-2">
                <ResendVerificationAction
                  email={pendingVerification}
                  variant="outline"
                  className="w-full"
                />

                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="w-full text-muted-foreground"
                  onClick={() => {
                    setPendingVerification(null)
                    setSubmitError(null)
                  }}
                >
                  Use a different email
                </Button>
              </div>
            </CardContent>
          </Card>
        ) : (
          <Card>
            <CardHeader>
              <CardTitle className="text-lg">Create Account</CardTitle>
              <CardDescription>
                Register with your details to get started.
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
                  <HoneypotField value={honeypot} onChange={setHoneypot} />

                  <FieldSet>
                    <FieldGroup className="gap-4">
                      <form.AppField name="fullName">
                        {(field) => (
                          <field.Input
                            type="text"
                            label="Full name"
                            placeholder="Ada Lovelace"
                            autoComplete="name"
                            maxLength={120}
                            startAddon={<UserIcon />}
                          />
                        )}
                      </form.AppField>

                      <form.AppField name="email">
                        {(field) => (
                          <field.Input
                            type="email"
                            label="Email"
                            placeholder="you@example.com"
                            autoComplete="email"
                            maxLength={255}
                            startAddon={<MailIcon />}
                          />
                        )}
                      </form.AppField>

                      <form.AppField name="password">
                        {(field) => (
                          <field.Input
                            type="password"
                            label="Password"
                            placeholder="Minimum 8 characters"
                            autoComplete="new-password"
                            maxLength={72}
                            startAddon={<LockKeyholeIcon />}
                          />
                        )}
                      </form.AppField>

                      <form.AppField name="confirmPassword">
                        {(field) => (
                          <field.Input
                            type="password"
                            label="Confirm password"
                            placeholder="Re-enter your password"
                            autoComplete="new-password"
                            maxLength={72}
                            startAddon={<LockKeyholeIcon />}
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

                  <TurnstileWidget
                    enabled={captcha.enabled}
                    siteKey={captcha.siteKey}
                    action="register"
                    resetCounter={captcha.resetCounter}
                    onTokenChange={captcha.setToken}
                  />

                  <form.SubmitButton
                    size="lg"
                    className="w-full"
                    disabled={captcha.enabled && !captcha.token}
                    loadingLabel="Creating account..."
                  >
                    <UserPlusIcon />
                    Create Account
                  </form.SubmitButton>
                </form>
              </form.AppForm>
            </CardContent>
          </Card>
        )}

        {!pendingVerification && (
          <AuthFooter
            prompt="Already have an account?"
            actionLabel="Login"
            actionTo="/login"
            actionSearch={redirect ? { redirect } : undefined}
            showLegal
          />
        )}
      </div>
    </main>
  )
}
