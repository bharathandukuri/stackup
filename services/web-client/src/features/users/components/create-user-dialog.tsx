import { useState } from "react"
import {
  AlertCircleIcon,
  CheckIcon,
  CopyIcon,
  RefreshCwIcon,
  UserPlusIcon,
} from "lucide-react"
import { useAppForm } from "@/components/form"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { Field, FieldError, FieldGroup, FieldLabel } from "@/components/ui/field"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Switch } from "@/components/ui/switch"
import { useCreateUserMutation } from "@/features/users/hooks/use-users-queries"
import {
  createUserSchema,
  type CreateUserFormValues,
} from "@/features/users/schemas/user-schemas"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"
import {
  USER_ROLE_LABELS,
  generateTemporaryPassword,
} from "./user-form-shared"

const DEFAULT_VALUES: CreateUserFormValues = {
  fullName: "",
  email: "",
  password: "",
  role: "CANDIDATE",
  emailVerified: true,
  mustChangePassword: true,
}

interface CreateUserDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
}

/**
 * Centered modal allowing admins to provision a new user account directly.
 */
export function CreateUserDialog({
  open,
  onOpenChange,
}: CreateUserDialogProps) {
  const createUserMutation = useCreateUserMutation()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [copiedPassword, setCopiedPassword] = useState(false)

  const form = useAppForm({
    defaultValues: DEFAULT_VALUES,
    validators: {
      onBlur: createUserSchema,
      onChange: createUserSchema,
      onSubmit: createUserSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      try {
        const created = await createUserMutation.mutateAsync({
          fullName: value.fullName.trim(),
          email: value.email.trim(),
          password: value.password,
          role: value.role,
          emailVerified: value.emailVerified,
          mustChangePassword: value.mustChangePassword,
        })

        notify.success("User created", {
          description: created.emailVerified
            ? `${created.fullName} (${created.role}) can now sign in.`
            : `${created.fullName} created. Verification email queued.`,
        })

        form.reset()
        setCopiedPassword(false)
        onOpenChange(false)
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

        if (
          parsed.code === API_ERROR_CODES.VALIDATION_ERROR &&
          parsed.fieldErrors
        ) {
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
          if (parsed.fieldErrors.role) {
            form.setFieldMeta("role", (prev) => ({
              ...prev,
              isTouched: true,
              errorMap: {
                ...prev.errorMap,
                onChange: parsed.fieldErrors?.role,
              },
            }))
          }
          setSubmitError(parsed.message)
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

  const handleDialogOpenChange = (nextOpen: boolean) => {
    if (!nextOpen && createUserMutation.isPending) {
      return
    }
    if (!nextOpen) {
      form.reset()
      setSubmitError(null)
      setCopiedPassword(false)
    }
    onOpenChange(nextOpen)
  }

  const handleGeneratePassword = async () => {
    const generated = generateTemporaryPassword()
    form.setFieldValue("password", generated)
    try {
      await navigator.clipboard.writeText(generated)
      setCopiedPassword(true)
      window.setTimeout(() => setCopiedPassword(false), 2000)
    } catch {
      // Clipboard may be unavailable in restricted contexts; field is still populated.
    }
  }

  return (
    <Dialog open={open} onOpenChange={handleDialogOpenChange}>
      <DialogContent className="rounded-2xl sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="font-heading text-lg font-semibold">
            Add new user
          </DialogTitle>
          <DialogDescription>
            Create an account, assign its initial role, and configure
            verification and password requirements.
          </DialogDescription>
        </DialogHeader>

        <form.AppForm>
          <form
            onSubmit={(e) => {
              e.preventDefault()
              e.stopPropagation()
              void form.handleSubmit()
            }}
            className="space-y-4"
            noValidate
          >
            {submitError && (
              <Alert variant="destructive" className="rounded-xl">
                <AlertCircleIcon />
                <AlertDescription>{submitError}</AlertDescription>
              </Alert>
            )}

            <FieldGroup className="gap-3.5">
              <form.AppField name="fullName">
                {(field) => (
                  <field.Input
                    label="Full name"
                    placeholder="Ada Lovelace"
                    autoComplete="off"
                    required
                  />
                )}
              </form.AppField>

              <form.AppField name="email">
                {(field) => (
                  <field.Input
                    type="email"
                    label="Email address"
                    placeholder="ada@example.com"
                    autoComplete="off"
                    required
                  />
                )}
              </form.AppField>

              <form.AppField name="password">
                {(field) => (
                  <field.Input
                    type="password"
                    label="Temporary password"
                    placeholder="Minimum 8 characters"
                    autoComplete="new-password"
                    required
                    labelAction={
                      <button
                        type="button"
                        onClick={() => void handleGeneratePassword()}
                        className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline"
                      >
                        {copiedPassword ? (
                          <>
                            <CheckIcon className="size-3" />
                            Copied
                          </>
                        ) : (
                          <>
                            <RefreshCwIcon className="size-3" />
                            Generate &amp; copy
                            <CopyIcon className="size-2.5 opacity-70" />
                          </>
                        )}
                      </button>
                    }
                  />
                )}
              </form.AppField>

              <form.Field name="role">
                {(field) => {
                  const isInvalid =
                    field.state.meta.isTouched && !field.state.meta.isValid
                  return (
                    <Field data-invalid={isInvalid || undefined}>
                      <FieldLabel htmlFor="create-user-role">
                        Role
                        <span className="ml-0.5 text-destructive">*</span>
                      </FieldLabel>
                      <Select
                        value={field.state.value}
                        onValueChange={(nextValue) => {
                          if (
                            nextValue === "CANDIDATE" ||
                            nextValue === "CREATOR" ||
                            nextValue === "ADMIN"
                          ) {
                            field.handleChange(nextValue)
                          }
                        }}
                      >
                        <SelectTrigger
                          id="create-user-role"
                          className="w-full rounded-xl"
                        >
                          <SelectValue>
                            {USER_ROLE_LABELS[field.state.value]}
                          </SelectValue>
                        </SelectTrigger>
                        <SelectContent className="rounded-xl">
                          <SelectItem value="CANDIDATE">
                            Candidate — Takes assessments
                          </SelectItem>
                          <SelectItem value="CREATOR">
                            Creator — Authors assessments
                          </SelectItem>
                          <SelectItem value="ADMIN">
                            Admin — Full platform management
                          </SelectItem>
                        </SelectContent>
                      </Select>
                      {isInvalid && (
                        <FieldError
                          errors={field.state.meta.errors.map((err) =>
                            typeof err === "string" ? { message: err } : err,
                          )}
                        />
                      )}
                    </Field>
                  )
                }}
              </form.Field>

              <div className="grid gap-2.5 sm:grid-cols-2">
                <form.Field name="emailVerified">
                  {(field) => (
                    <label className="flex cursor-pointer items-center justify-between gap-3 rounded-xl border border-border/70 bg-muted/25 px-3 py-2.5">
                      <div className="space-y-0.5">
                        <span className="block text-xs font-medium text-foreground">
                          Mark email verified
                        </span>
                        <span className="block text-[11px] text-muted-foreground">
                          {field.state.value
                            ? "Can sign in right away"
                            : "Sends verification email"}
                        </span>
                      </div>
                      <Switch
                        size="sm"
                        checked={field.state.value}
                        onCheckedChange={(checked) =>
                          field.handleChange(checked)
                        }
                      />
                    </label>
                  )}
                </form.Field>

                <form.Field name="mustChangePassword">
                  {(field) => (
                    <label className="flex cursor-pointer items-center justify-between gap-3 rounded-xl border border-border/70 bg-muted/25 px-3 py-2.5">
                      <div className="space-y-0.5">
                        <span className="block text-xs font-medium text-foreground">
                          Require password change
                        </span>
                        <span className="block text-[11px] text-muted-foreground">
                          Prompt rotation on sign-in
                        </span>
                      </div>
                      <Switch
                        size="sm"
                        checked={field.state.value}
                        onCheckedChange={(checked) =>
                          field.handleChange(checked)
                        }
                      />
                    </label>
                  )}
                </form.Field>
              </div>
            </FieldGroup>

            <DialogFooter className="pt-2">
              <Button
                type="button"
                variant="outline"
                className="rounded-xl"
                disabled={createUserMutation.isPending}
                onClick={() => handleDialogOpenChange(false)}
              >
                Cancel
              </Button>
              <form.SubmitButton
                loadingLabel="Creating user..."
                className="rounded-xl"
              >
                <UserPlusIcon />
                Create user
              </form.SubmitButton>
            </DialogFooter>
          </form>
        </form.AppForm>
      </DialogContent>
    </Dialog>
  )
}
