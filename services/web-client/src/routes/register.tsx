import { useState } from "react"
import { Link, Navigate, createFileRoute, useNavigate } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  LockKeyholeIcon,
  MailIcon,
  UserIcon,
  UserPlusIcon,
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
import { useAuth } from "@/features/auth/context/auth-context"
import {
  registerSchema,
  type RegisterFormValues,
} from "@/features/auth/schemas/auth-schemas"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"

export const Route = createFileRoute("/register")({
  component: RegisterPage,
})

const DEFAULT_VALUES: RegisterFormValues = {
  fullName: "",
  email: "",
  password: "",
  confirmPassword: "",
}

function RegisterPage() {
  const navigate = useNavigate()
  const { isAuthenticated, register } = useAuth()
  const [submitError, setSubmitError] = useState<string | null>(null)

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: registerSchema,
      onChange: registerSchema,
      onSubmit: registerSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      try {
        await register({
          fullName: value.fullName.trim(),
          email: value.email.trim(),
          password: value.password,
        })
        await navigate({ to: "/", replace: true })
      } catch (error) {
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

        setSubmitError(parsed.message)
      }
    },
  })

  if (isAuthenticated) {
    return <Navigate to="/" replace />
  }

  return (
    <div className="flex min-h-screen flex-col px-4">
      <main className="flex flex-1 items-center justify-center py-12">
        <div className="w-full max-w-sm space-y-6">
          <div className="flex justify-center">
            <BrandMark layout="horizontal" showTagline={false} size="md" />
          </div>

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

                  <form.SubmitButton
                    size="lg"
                    className="w-full"
                    loadingLabel="Creating account..."
                  >
                    <UserPlusIcon />
                    Create Account
                  </form.SubmitButton>
                </form>
              </form.AppForm>
            </CardContent>
          </Card>

          <p className="text-center text-sm text-muted-foreground">
            Already have an account?{" "}
            <Link
              to="/login"
              className="font-medium text-primary underline-offset-4 hover:underline"
            >
              Login
            </Link>
          </p>
        </div>
      </main>

      <footer className="py-6 text-center">
        <p className="text-xs text-muted-foreground/80">
          By continuing, you agree to our{" "}
          <Link
            to="/terms"
            className="underline underline-offset-4 transition-colors hover:text-foreground"
          >
            Terms of Service
          </Link>{" "}
          and{" "}
          <Link
            to="/privacy"
            className="underline underline-offset-4 transition-colors hover:text-foreground"
          >
            Privacy Policy
          </Link>
          .
        </p>
      </footer>
    </div>
  )
}
