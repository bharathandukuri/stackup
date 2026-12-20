import { useState } from "react"
import { Link, Navigate, createFileRoute } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowRightIcon,
  CheckCircle2Icon,
  KeyRoundIcon,
  LockKeyholeIcon,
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
import { AuthFooter } from "@/features/auth/components/auth-footer"
import { useAuth } from "@/features/auth/context/auth-context"
import { useResetPasswordMutation } from "@/features/auth/hooks/use-auth-queries"
import {
  resetPasswordSchema,
  type ResetPasswordFormValues,
} from "@/features/auth/schemas/auth-schemas"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

export const Route = createFileRoute("/reset-password")({
  validateSearch: (search: Record<string, unknown>) => ({
    token: typeof search.token === "string" ? search.token : "",
  }),
  component: ResetPasswordPage,
})

const DEFAULT_VALUES: ResetPasswordFormValues = {
  newPassword: "",
  confirmPassword: "",
}

function ResetPasswordPage() {
  const { token } = Route.useSearch()
  const { isAuthenticated } = useAuth()
  const resetMutation = useResetPasswordMutation()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [isResetComplete, setIsResetComplete] = useState(false)

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: resetPasswordSchema,
      onChange: resetPasswordSchema,
      onSubmit: resetPasswordSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      try {
        await resetMutation.mutateAsync({
          token: token.trim(),
          newPassword: value.newPassword,
        })
        setIsResetComplete(true)
        notify.success("Password updated", {
          description: "You can now sign in with your new password.",
        })
      } catch (error) {
        const parsed = parseApiError(error)

        if (parsed.code === API_ERROR_CODES.VALIDATION_ERROR && parsed.fieldErrors?.newPassword) {
          form.setFieldMeta("newPassword", (prev) => ({
            ...prev,
            isTouched: true,
            errorMap: {
              ...prev.errorMap,
              onChange: parsed.fieldErrors!.newPassword,
            },
          }))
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

  if (isAuthenticated) {
    return <Navigate to="/" replace />
  }

  return (
    <main className="flex min-h-screen items-center justify-center px-4 py-12">
      <div className="w-full max-w-sm space-y-6">
        <div className="flex justify-center">
          <BrandMark layout="horizontal" showTagline={false} size="md" />
        </div>

        {!token.trim() ? (
          <Card>
            <CardHeader className="text-center">
              <div className="mx-auto mb-2 flex size-12 items-center justify-center rounded-2xl bg-destructive/10 text-destructive ring-1 ring-destructive/20">
                <AlertCircleIcon className="size-6" />
              </div>
              <CardTitle className="text-lg">Invalid reset link</CardTitle>
              <CardDescription>
                This password reset link is missing a token or is malformed.
              </CardDescription>
            </CardHeader>
            <CardContent>
              <Button
                size="lg"
                className="w-full"
                nativeButton={false}
                render={<Link to="/forgot-password" />}
              >
                Request a new reset link
              </Button>
            </CardContent>
          </Card>
        ) : isResetComplete ? (
          <Card>
            <CardHeader className="text-center">
              <div className="mx-auto mb-2 flex size-12 items-center justify-center rounded-2xl bg-primary/10 text-primary ring-1 ring-primary/20">
                <CheckCircle2Icon className="size-6" />
              </div>
              <CardTitle className="text-lg">Password updated</CardTitle>
              <CardDescription>
                Your password has been reset. You can now sign in with your new
                password.
              </CardDescription>
            </CardHeader>
            <CardContent>
              <Button
                size="lg"
                className="w-full"
                nativeButton={false}
                render={<Link to="/login" />}
              >
                Continue to Login
                <ArrowRightIcon />
              </Button>
            </CardContent>
          </Card>
        ) : (
          <Card>
            <CardHeader>
              <CardTitle className="text-lg">Reset Password</CardTitle>
              <CardDescription>
                Choose a new password for your account.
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

                  <form.SubmitButton
                    size="lg"
                    className="w-full"
                    loadingLabel="Updating password..."
                  >
                    <KeyRoundIcon />
                    Reset Password
                  </form.SubmitButton>
                </form>
              </form.AppForm>
            </CardContent>
          </Card>
        )}

        <AuthFooter
          prompt="Remembered your password?"
          actionLabel="Back to Login"
          actionTo="/login"
        />
      </div>
    </main>
  )
}
