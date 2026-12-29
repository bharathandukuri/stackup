import { useId, type ReactNode } from "react"
import { cva, type VariantProps } from "class-variance-authority"
import { cn } from "cn"
import {
  Field,
  FieldContent,
  FieldDescription,
  FieldError,
  FieldLabel,
} from "@/components/ui/field"
import { useFieldContext } from "./form-context"

const fieldSpacingVariants = cva("", {
  variants: {
    size: {
      sm: "gap-1.5",
      default: "gap-2",
      lg: "gap-3",
    },
  },
  defaultVariants: {
    size: "default",
  },
})

export interface FormBaseProps extends VariantProps<typeof fieldSpacingVariants> {
  controlId?: string
  label?: ReactNode
  labelAction?: ReactNode
  description?: ReactNode
  descriptionPlacement?: "before" | "after"
  orientation?: "vertical" | "horizontal" | "responsive"
  labelPlacement?: "start" | "end"
  required?: boolean
  disabled?: boolean
  hideError?: boolean
  className?: string
  labelClassName?: string
  descriptionClassName?: string
  errorClassName?: string
}

interface FormBaseLayoutProps extends FormBaseProps {
  children: ReactNode
}

function normalizeFieldErrors(
  rawErrors: ReadonlyArray<unknown>,
): Array<{ message?: string } | undefined> {
  return rawErrors.map((err) => {
    if (typeof err === "string") {
      return { message: err }
    }
    if (err && typeof err === "object" && "message" in err) {
      const message = (err as { message?: unknown }).message
      return typeof message === "string" ? { message } : undefined
    }
    return undefined
  })
}

/**
 * Shared TanStack Form field wrapper providing consistent hierarchy for
 * label, optional label action, description, control, and validation errors.
 */
export function FormBase({
  controlId: controlIdProp,
  label,
  labelAction,
  description,
  descriptionPlacement = "after",
  orientation = "vertical",
  labelPlacement = "start",
  size = "default",
  required = false,
  disabled = false,
  hideError = false,
  className,
  labelClassName,
  descriptionClassName,
  errorClassName,
  children,
}: FormBaseLayoutProps) {
  const field = useFieldContext<unknown>()
  const reactId = useId()
  const resolvedControlId = controlIdProp ?? field.name
  const resolvedLabelId = `${resolvedControlId}-${reactId.replace(/[^a-zA-Z0-9_-]/g, "")}-label`
  const isInvalid = field.state.meta.isTouched && !field.state.meta.isValid
  const normalizedErrors = normalizeFieldErrors(field.state.meta.errors)
  const hasErrors = !hideError && isInvalid && normalizedErrors.length > 0

  const labelNode = label ? (
    labelAction ? (
      <div className="flex w-full items-center justify-between gap-2">
        <FieldLabel
          id={resolvedLabelId}
          htmlFor={resolvedControlId}
          className={cn(labelClassName)}
        >
          <span>{label}</span>
          {required && (
            <span aria-hidden="true" className="text-destructive">
              *
            </span>
          )}
        </FieldLabel>
        <div className="shrink-0">{labelAction}</div>
      </div>
    ) : (
      <FieldLabel
        id={resolvedLabelId}
        htmlFor={resolvedControlId}
        className={cn(labelClassName)}
      >
        <span>{label}</span>
        {required && (
          <span aria-hidden="true" className="text-destructive">
            *
          </span>
        )}
      </FieldLabel>
    )
  ) : null

  const descriptionNode = description ? (
    <FieldDescription className={cn(descriptionClassName)}>
      {description}
    </FieldDescription>
  ) : null

  const errorNode = hasErrors ? (
    <FieldError errors={normalizedErrors} className={cn(errorClassName)} />
  ) : null

  if (orientation === "horizontal" || orientation === "responsive") {
    return (
      <Field
        orientation={orientation}
        data-invalid={isInvalid || undefined}
        data-disabled={disabled || undefined}
        className={cn(fieldSpacingVariants({ size }), className)}
      >
        {labelPlacement === "start" ? (
          <>
            <FieldContent>
              {labelNode}
              {descriptionPlacement === "before" && descriptionNode}
            </FieldContent>
            <div className="flex flex-col gap-1.5">
              {children}
              {descriptionPlacement === "after" && descriptionNode}
              {errorNode}
            </div>
          </>
        ) : (
          <>
            {children}
            <FieldContent>
              {labelNode}
              {descriptionNode}
              {errorNode}
            </FieldContent>
          </>
        )}
      </Field>
    )
  }

  return (
    <Field
      orientation="vertical"
      data-invalid={isInvalid || undefined}
      data-disabled={disabled || undefined}
      className={cn(fieldSpacingVariants({ size }), className)}
    >
      {labelPlacement === "start" && labelNode}
      {descriptionPlacement === "before" && descriptionNode}
      {children}
      {labelPlacement === "end" && labelNode}
      {descriptionPlacement === "after" && descriptionNode}
      {errorNode}
    </Field>
  )
}
