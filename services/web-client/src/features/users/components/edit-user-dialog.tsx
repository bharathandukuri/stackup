import { useState } from "react"
import {
  AlertCircleIcon,
  CheckIcon,
  CopyIcon,
  RefreshCwIcon,
  SaveIcon,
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
import type { User } from "@/features/auth/types/auth"
import { useUpdateUserMutation } from "@/features/users/hooks/use-users-queries"
import {
  updateUserSchema,
  type UpdateUserFormValues,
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

function toFormValues(user: User): UpdateUserFormValues {
  return {
    fullName: user.fullName,
    email: user.email,
    password: "",
    role: user.role,
    enabled: user.enabled,
    emailVerified: user.emailVerified,
    mustChangePassword: user.mustChangePassword,
  }
}

interface EditUserDialogProps {
  user: User | null
  currentUserId?: string
  onOpenChange: (open: boolean) => void
}

/**
 * Centered modal allowing admins to edit an existing user's profile, role, and flags.
 */
export function EditUserDialog({
  user,
  currentUserId,
  onOpenChange,
}: EditUserDialogProps) {
  return (
    <Dialog open={user !== null} onOpenChange={onOpenChange}>
      <DialogContent className="rounded-2xl sm:max-w-lg">
        {user && (
          <EditUserForm
            key={user.id}
            user={user}
            isSelf={user.id === currentUserId}
            onClose={() => onOpenChange(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  )
}

interface EditUserFormProps {
  user: User
  isSelf: boolean
  onClose: () => void
}

function EditUserForm({ user, isSelf, onClose }: EditUserFormProps) {
  const updateUserMutation = useUpdateUserMutation()
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [copiedPassword, setCopiedPassword] = useState(false)

  const form = useAppForm({
    defaultValues: toFormValues(user),
    validators: {
      onBlur: updateUserSchema,
      onChange: updateUserSchema,
      onSubmit: updateUserSchema,
    },
    onSubmit: async ({ value }) => {
      if (isSelf) {
        return
      }
      setSubmitError(null)
      try {
        const trimmedPassword = value.password.trim()
        const updated = await updateUserMutation.mutateAsync({
          userId: user.id,
          input: {
            fullName: value.fullName.trim(),
            email: value.email.trim(),
            role: value.role,
            enabled: value.enabled,
            emailVerified: value.emailVerified,
            mustChangePassword: value.mustChangePassword,
            ...(trimmedPassword.length > 0 ? { password: value.password } : {}),
          },
        })

        notify.success("User updated", {
          description: `Saved changes for ${updated.fullName}.`,
        })

        onClose()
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
    <>
      <DialogHeader>
        <DialogTitle className="font-heading text-lg font-semibold">
          Edit user
        </DialogTitle>
        <DialogDescription>
          Update profile details, role, and access flags for {user.email}.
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
                  disabled={isSelf}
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
                  disabled={isSelf}
                  required
                />
              )}
            </form.AppField>

            <form.Field name="role">
              {(field) => {
                const isInvalid =
                  field.state.meta.isTouched && !field.state.meta.isValid
                return (
                  <Field data-invalid={isInvalid || undefined}>
                    <FieldLabel htmlFor="edit-user-role">
                      Role
                      <span className="ml-0.5 text-destructive">*</span>
                    </FieldLabel>
                    <Select
                      disabled={isSelf}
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
                        id="edit-user-role"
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

            <form.AppField name="password">
              {(field) => (
                <field.Input
                  type="password"
                  label="New password (optional)"
                  placeholder="Leave blank to keep current password"
                  autoComplete="new-password"
                  disabled={isSelf}
                  labelAction={
                    <button
                      type="button"
                      disabled={isSelf}
                      onClick={() => void handleGeneratePassword()}
                      className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline disabled:opacity-50"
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

            <div className="grid gap-2.5 sm:grid-cols-3">
              <form.Field name="enabled">
                {(field) => (
                  <label className="flex cursor-pointer items-center justify-between gap-2.5 rounded-xl border border-border/70 bg-muted/25 px-3 py-2.5">
                    <div className="space-y-0.5">
                      <span className="block text-xs font-medium text-foreground">
                        Account active
                      </span>
                      <span className="block text-[11px] text-muted-foreground">
                        {field.state.value ? "Enabled" : "Disabled"}
                      </span>
                    </div>
                    <Switch
                      size="sm"
                      disabled={isSelf}
                      checked={field.state.value}
                      onCheckedChange={(checked) => field.handleChange(checked)}
                    />
                  </label>
                )}
              </form.Field>

              <form.Field name="emailVerified">
                {(field) => (
                  <label className="flex cursor-pointer items-center justify-between gap-2.5 rounded-xl border border-border/70 bg-muted/25 px-3 py-2.5">
                    <div className="space-y-0.5">
                      <span className="block text-xs font-medium text-foreground">
                        Email verified
                      </span>
                      <span className="block text-[11px] text-muted-foreground">
                        {field.state.value ? "Confirmed" : "Pending"}
                      </span>
                    </div>
                    <Switch
                      size="sm"
                      disabled={isSelf}
                      checked={field.state.value}
                      onCheckedChange={(checked) => field.handleChange(checked)}
                    />
                  </label>
                )}
              </form.Field>

              <form.Field name="mustChangePassword">
                {(field) => (
                  <label className="flex cursor-pointer items-center justify-between gap-2.5 rounded-xl border border-border/70 bg-muted/25 px-3 py-2.5">
                    <div className="space-y-0.5">
                      <span className="block text-xs font-medium text-foreground">
                        Rotate pass
                      </span>
                      <span className="block text-[11px] text-muted-foreground">
                        {field.state.value ? "Required" : "Optional"}
                      </span>
                    </div>
                    <Switch
                      size="sm"
                      disabled={isSelf}
                      checked={field.state.value}
                      onCheckedChange={(checked) => field.handleChange(checked)}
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
              disabled={updateUserMutation.isPending}
              onClick={onClose}
            >
              Cancel
            </Button>
            <form.SubmitButton
              loadingLabel="Saving..."
              disabled={isSelf}
              className="rounded-xl"
            >
              <SaveIcon />
              Save changes
            </form.SubmitButton>
          </DialogFooter>
        </form>
      </form.AppForm>
    </>
  )
}
