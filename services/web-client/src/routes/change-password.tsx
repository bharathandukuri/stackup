import { useState } from "react"
import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  KeyRoundIcon,
  LockKeyholeIcon,
  LogOutIcon,
  ShieldAlertIcon,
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
import { Spinner } from "@/components/ui/spinner"
import {
  TurnstileWidget,
  useTurnstileCaptcha,
} from "@/features/auth/components/turnstile-widget"
import { useAuth } from "@/features/auth/context/auth-context"
import { useChangePasswordMutation } from "@/features/auth/hooks/use-auth-queries"
import {
  changePasswordSchema,
  type ChangePasswordFormValues,
} from "@/features/auth/schemas/auth-schemas"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"
import { parseRedirectLocation, sanitizeRedirect } from "@/lib/redirect"
import { requireAuthBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/change-password")({
  validateSearch: (search: Record<string, unknown>): { redirect?: string } => {
    const redirect =
      typeof search.redirect === "string"
        ? sanitizeRedirect(search.redirect)
        : undefined
    return redirect && redirect !== "/" ? { redirect } : {}
  },
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location, {
      allowPasswordChangeRequired: true,
    }),
  component: ChangePasswordPage,
})

const DEFAULT_VALUES: ChangePasswordFormValues = {
  currentPassword: "",
  newPassword: "",
  confirmPassword: "",
}

function ChangePasswordPage() {
  const { redirect } = Route.useSearch()
  const navigate = useNavigate()
  const { user, isLoggingOut, logout } = useAuth()
  const changePasswordMutation = useChangePasswordMutation()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const isForced = Boolean(user?.mustChangePassword)
  const captcha = useTurnstileCaptcha()

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: changePasswordSchema,
      onChange: changePasswordSchema,
      onSubmit: changePasswordSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      if (captcha.enabled && !captcha.token) {
        setSubmitError("Please complete the security verification check.")
        return
      }
      try {
        await changePasswordMutation.mutateAsync({
          currentPassword: value.currentPassword,
          newPassword: value.newPassword,
          captchaToken: captcha.token ?? undefined,
        })
        notify.success("Password updated", {
          description: "Your new password is active.",
        })
        const target = parseRedirectLocation(redirect)
        await navigate({
          to: target.pathname as "/",
          ...(target.search ? { search: target.search as never } : {}),
          ...(target.hash ? { hash: target.hash } : {}),
          replace: true,
        })
      } catch (error) {
        captcha.reset()
        const parsed = parseApiError(error)

        if (parsed.code === API_ERROR_CODES.VALIDATION_ERROR && parsed.fieldErrors) {
          for (const fieldName of ["currentPassword", "newPassword"] as const) {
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

        setSubmitError(parsed.message)
      }
    },
  })

  const handleLogout = async () => {
    try {
      await logout()
      notify.success("Signed out", {
        description: "Your session has ended.",
      })
    } finally {
      await navigate({ to: "/login", replace: true })
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center px-4 py-12">
      <div className="w-full max-w-sm space-y-6">
        <div className="flex justify-center">
          <BrandMark layout="horizontal" showTagline={false} size="md" />
        </div>

        <Card>
          <CardHeader>
            <CardTitle className="text-lg">
              {isForced ? "Update Default Password" : "Change Password"}
            </CardTitle>
            <CardDescription>
              {isForced
                ? "Replace the initial administrator password before continuing."
                : "Update your account password and refresh active sessions."}
            </CardDescription>
          </CardHeader>

          <CardContent className="space-y-5">
            {isForced && (
              <div
                role="status"
                className="flex items-start gap-2.5 rounded-2xl border border-primary/25 bg-primary/5 p-3.5 text-left"
              >
                <ShieldAlertIcon className="mt-0.5 size-4 shrink-0 text-primary" />
                <p className="text-xs leading-relaxed text-muted-foreground">
                  First-login security check for{" "}
                  <span className="font-medium text-foreground">
                    {user?.email}
                  </span>
                  . Choose a strong personal password to unlock the workspace.
                </p>
              </div>
            )}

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
                    <form.AppField name="currentPassword">
                      {(field) => (
                        <field.Input
                          type="password"
                          label="Current password"
                          placeholder="Enter current password"
                          autoComplete="current-password"
                          startAddon={<LockKeyholeIcon />}
                        />
                      )}
                    </form.AppField>

                    <form.AppField name="newPassword">
                      {(field) => (
                        <field.Input
                          type="password"
                          label="New password"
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
                          label="Confirm new password"
                          placeholder="Re-enter your new password"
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
                  action="change_password"
                  resetCounter={captcha.resetCounter}
                  onTokenChange={captcha.setToken}
                />

                <form.SubmitButton
                  size="lg"
                  className="w-full"
                  disabled={captcha.enabled && !captcha.token}
                  loadingLabel="Updating password..."
                >
                  <KeyRoundIcon />
                  {isForced ? "Save & Continue" : "Update Password"}
                </form.SubmitButton>
              </form>
            </form.AppForm>
          </CardContent>
        </Card>

        <div className="flex justify-center">
          {isForced ? (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              className="text-muted-foreground"
              disabled={isLoggingOut}
              onClick={() => void handleLogout()}
            >
              {isLoggingOut ? <Spinner /> : <LogOutIcon />}
              Sign out instead
            </Button>
          ) : (
            <Button
              variant="ghost"
              size="sm"
              className="text-muted-foreground"
              nativeButton={false}
              render={<Link to="/" />}
            >
              <ArrowLeftIcon />
              Back to Dashboard
            </Button>
          )}
        </div>
      </div>
    </main>
  )
}
