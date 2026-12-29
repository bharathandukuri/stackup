import { ImageInput, type ImageInputProps } from "@/components/ui/image-input"
import { FormBase, type FormBaseProps } from "./form-base"
import { useFieldContext } from "./form-context"

type BaseImageInputProps = Omit<
  ImageInputProps,
  "value" | "defaultValue" | "onChange" | "onBlur" | "name" | "id" | "aria-invalid"
>

export interface FormImageInputProps extends FormBaseProps, BaseImageInputProps {}

/**
 * TanStack Form-bound wrapper around `ImageInput`.
 */
export function FormImageInput({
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
  ...imageProps
}: FormImageInputProps) {
  const field = useFieldContext<File | null>()
  const isInvalid = field.state.meta.isTouched && !field.state.meta.isValid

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
      <ImageInput
        id={field.name}
        name={field.name}
        value={field.state.value ?? null}
        onBlur={field.handleBlur}
        onChange={(nextFile) => field.handleChange(nextFile)}
        aria-invalid={isInvalid}
        required={required}
        disabled={disabled}
        {...imageProps}
      />
    </FormBase>
  )
}
