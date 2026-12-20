import type { ComponentProps, ReactNode } from "react"
import { Button } from "@/components/ui/button"
import { Spinner } from "@/components/ui/spinner"
import { useFormContext } from "./form-context"

export interface FormSubmitButtonProps
  extends Omit<ComponentProps<typeof Button>, "type"> {
  loadingLabel?: ReactNode
  disableWhenInvalid?: boolean
}

export function FormSubmitButton({
  children,
  loadingLabel,
  disableWhenInvalid = false,
  disabled,
  ...buttonProps
}: FormSubmitButtonProps) {
  const form = useFormContext()

  return (
    <form.Subscribe
      selector={(state) => ({
        isSubmitting: state.isSubmitting,
        canSubmit: state.canSubmit,
      })}
    >
      {({ isSubmitting, canSubmit }) => (
        <Button
          type="submit"
          disabled={
            disabled || isSubmitting || (disableWhenInvalid && !canSubmit)
          }
          {...buttonProps}
        >
          {isSubmitting ? (
            <>
              <Spinner />
              {loadingLabel ?? children}
            </>
          ) : (
            children
          )}
        </Button>
      )}
    </form.Subscribe>
  )
}
