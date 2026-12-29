import { useId } from "react"
import {
  MarkdownEditor,
  type MarkdownEditorProps,
} from "@/components/ui/markdown-editor"
import { FormBase, type FormBaseProps } from "./form-base"
import { useFieldContext } from "./form-context"

type BaseMarkdownEditorProps = Omit<
  MarkdownEditorProps,
  "value" | "defaultValue" | "onChange" | "onBlur" | "name" | "id" | "aria-invalid"
>

export interface FormMarkdownEditorProps
  extends Omit<FormBaseProps, "controlId">,
    BaseMarkdownEditorProps {}

/**
 * TanStack Form-bound wrapper around `MarkdownEditor`.
 * Uses `useId()` to scope control and label IDs across multiple forms on one page.
 */
export function FormMarkdownEditor({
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
  ...editorProps
}: FormMarkdownEditorProps) {
  const field = useFieldContext<string>()
  const uid = useId().replace(/[^a-zA-Z0-9_-]/g, "")
  const controlId = `${field.name}-${uid}`
  const isInvalid = field.state.meta.isTouched && !field.state.meta.isValid

  return (
    <FormBase
      controlId={controlId}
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
      {(
        <MarkdownEditor
          id={controlId}
          name={field.name}
          value={field.state.value ?? ""}
          onBlur={field.handleBlur}
          onChange={(nextValue) => field.handleChange(nextValue)}
          aria-invalid={isInvalid}
          aria-label={typeof label === "string" ? label : field.name}
          required={required}
          disabled={disabled}
          {...editorProps}
        />
      )}
    </FormBase>
  )
}
