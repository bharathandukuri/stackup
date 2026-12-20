import type { ComponentProps } from "react"
import { FormBase, type FormBaseProps } from "./form-base"
import { useFieldContext } from "./form-context"
import { FormControlInput, type FormControlAddons } from "./form-control"

type NativeNumberInputProps = Omit<
  ComponentProps<"input">,
  "value" | "defaultValue" | "onChange" | "onBlur" | "name" | "id" | "type" | "size"
>

export interface FormNumberProps
  extends FormBaseProps,
    FormControlAddons,
    NativeNumberInputProps {
  /**
   * Value stored when the input is cleared (defaults to `undefined`).
   */
  emptyValue?: number | null | undefined
  /**
   * Clamp or transform parsed numeric values before updating form state.
   */
  allowDecimal?: boolean
}

export function FormNumber({
  emptyValue = undefined,
  allowDecimal = true,
  step,
  startAddon,
  endAddon,
  inputGroupClassName,
  inputClassName,
  label,
  labelAction,
  description,
  descriptionPlacement,
  orientation,
  labelPlacement,
  size,
  required,
  disabled,
  hideError,
  className,
  labelClassName,
  descriptionClassName,
  errorClassName,
  ...inputProps
}: FormNumberProps) {
  const field = useFieldContext<number | null | undefined>()
  const isInvalid = field.state.meta.isTouched && !field.state.meta.isValid

  const resolvedStep = step ?? (allowDecimal ? "any" : 1)
  const displayValue =
    field.state.value === null ||
    field.state.value === undefined ||
    Number.isNaN(field.state.value)
      ? ""
      : String(field.state.value)

  return (
    <FormBase
      label={label}
      labelAction={labelAction}
      description={description}
      descriptionPlacement={descriptionPlacement}
      orientation={orientation}
      labelPlacement={labelPlacement}
      size={size}
      required={required}
      disabled={disabled}
      hideError={hideError}
      className={className}
      labelClassName={labelClassName}
      descriptionClassName={descriptionClassName}
      errorClassName={errorClassName}
    >
      <FormControlInput
        id={field.name}
        name={field.name}
        type="number"
        inputMode={allowDecimal ? "decimal" : "numeric"}
        step={resolvedStep}
        value={displayValue}
        onBlur={field.handleBlur}
        onChange={(event) => {
          const raw = event.target.value
          if (raw === "") {
            field.handleChange(emptyValue)
            return
          }
          const parsed = allowDecimal
            ? event.target.valueAsNumber
            : Number.parseInt(raw, 10)
          if (!Number.isNaN(parsed)) {
            field.handleChange(parsed)
          }
        }}
        aria-invalid={isInvalid}
        required={required}
        disabled={disabled}
        startAddon={startAddon}
        endAddon={endAddon}
        inputGroupClassName={inputGroupClassName}
        inputClassName={inputClassName}
        {...inputProps}
      />
    </FormBase>
  )
}
