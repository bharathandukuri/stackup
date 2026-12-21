import { useState } from "react"
import { createFileRoute } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  MailCheckIcon,
  MailIcon,
  SendIcon,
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
import { HoneypotField } from "@/features/auth/components/honeypot-field"
import {
  TurnstileWidget,
  useTurnstileCaptcha,
} from "@/features/auth/components/turnstile-widget"
import { useForgotPasswordMutation } from "@/features/auth/hooks/use-auth-queries"
import {
  forgotPasswordSchema,
  type ForgotPasswordFormValues,
} from "@/features/auth/schemas/auth-schemas"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { redirectIfAuthenticatedBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/forgot-password")({
  beforeLoad: ({ context }) =>
    redirectIfAuthenticatedBeforeLoad(context.queryClient),
  component: ForgotPasswordPage,
})

const DEFAULT_VALUES: ForgotPasswordFormValues = {
  email: "",
}

function ForgotPasswordPage() {
  const forgotMutation = useForgotPasswordMutation()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)
  const [honeypot, setHoneypot] = useState("")
  const captcha = useTurnstileCaptcha()

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: forgotPasswordSchema,
      onChange: forgotPasswordSchema,
      onSubmit: forgotPasswordSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      setSuccessMessage(null)
      if (captcha.enabled && !captcha.token) {
        setSubmitError("Please complete the security verification check.")
        return
      }
      try {
        const res = await forgotMutation.mutateAsync({
          email: value.email.trim(),
          website: honeypot || undefined,
          captchaToken: captcha.token ?? undefined,
        })
        captcha.reset()
        setSuccessMessage(res.message)
      } catch (error) {
        captcha.reset()
        const parsed = parseApiError(error)

        if (parsed.code === API_ERROR_CODES.VALIDATION_ERROR && parsed.fieldErrors?.email) {
          form.setFieldMeta("email", (prev) => ({
            ...prev,
            isTouched: true,
            errorMap: { ...prev.errorMap, onChange: parsed.fieldErrors!.email },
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

  return (
    <main className="flex min-h-screen items-center justify-center px-4 py-12">
      <div className="w-full max-w-sm space-y-6">
        <div className="flex justify-center">
          <BrandMark layout="horizontal" showTagline={false} size="md" />
        </div>

        <Card>
          <CardHeader>
            <CardTitle className="text-lg">Forgot Password</CardTitle>
            <CardDescription>
              Enter your email address and we&apos;ll send a reset link.
            </CardDescription>
          </CardHeader>

          <CardContent className="space-y-4">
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
                  </FieldGroup>
                </FieldSet>

                {submitError && (
                  <Alert variant="destructive">
                    <AlertCircleIcon />
                    <AlertDescription>{submitError}</AlertDescription>
                  </Alert>
                )}

                {successMessage && (
                  <Alert>
                    <MailCheckIcon />
                    <AlertDescription>{successMessage}</AlertDescription>
                  </Alert>
                )}

                <TurnstileWidget
                  enabled={captcha.enabled}
                  siteKey={captcha.siteKey}
                  action="forgot_password"
                  resetCounter={captcha.resetCounter}
                  onTokenChange={captcha.setToken}
                />

                <form.SubmitButton
                  size="lg"
                  className="w-full"
                  disabled={captcha.enabled && !captcha.token}
                  loadingLabel="Sending reset link..."
                >
                  <SendIcon />
                  Send Reset Link
                </form.SubmitButton>
              </form>
            </form.AppForm>
          </CardContent>
        </Card>

        <AuthFooter
          prompt="Remembered your password?"
          actionLabel="Back to Login"
          actionTo="/login"
        />
      </div>
    </main>
  )
}
