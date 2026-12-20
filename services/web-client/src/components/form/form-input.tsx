import { useState, type ComponentProps } from "react"
import { EyeIcon, EyeOffIcon } from "lucide-react"
import { InputGroupButton } from "@/components/ui/input-group"
import { FormBase, type FormBaseProps } from "./form-base"
import { useFieldContext } from "./form-context"
import { FormControlInput, type FormControlAddons } from "./form-control"

export type FormInputType =
  | "text"
  | "email"
  | "password"
  | "search"
  | "tel"
  | "url"

type NativeInputProps = Omit<
  ComponentProps<"input">,
  "value" | "defaultValue" | "onChange" | "onBlur" | "name" | "id" | "type" | "size"
>

export interface FormInputProps
  extends FormBaseProps,
    FormControlAddons,
    NativeInputProps {
  type?: FormInputType
  showPasswordToggle?: boolean
}

export function FormInput({
  type = "text",
  showPasswordToggle = type === "password",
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
}: FormInputProps) {
  const field = useFieldContext<string>()
  const [showPassword, setShowPassword] = useState(false)

  const isInvalid = field.state.meta.isTouched && !field.state.meta.isValid
  const isPassword = type === "password"
  const resolvedType = isPassword && showPassword ? "text" : type

  const resolvedEndAddon =
    isPassword && showPasswordToggle && !endAddon ? (
      <InputGroupButton
        size="icon-xs"
        disabled={disabled}
        aria-label={showPassword ? "Hide password" : "Show password"}
        onClick={() => setShowPassword((prev) => !prev)}
      >
        {showPassword ? <EyeOffIcon /> : <EyeIcon />}
      </InputGroupButton>
    ) : (
      endAddon
    )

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
        type={resolvedType}
        value={field.state.value ?? ""}
        onBlur={field.handleBlur}
        onChange={(event) => field.handleChange(event.target.value)}
        aria-invalid={isInvalid}
        required={required}
        disabled={disabled}
        startAddon={startAddon}
        endAddon={resolvedEndAddon}
        inputGroupClassName={inputGroupClassName}
        inputClassName={inputClassName}
        {...inputProps}
      />
    </FormBase>
  )
}
