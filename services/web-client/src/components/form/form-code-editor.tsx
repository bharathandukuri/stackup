import { useId } from "react"
import {
  CodeEditor,
  type CodeEditorProps,
} from "@/components/ui/code-editor"
import { FormBase, type FormBaseProps } from "./form-base"
import { useFieldContext } from "./form-context"

type BaseCodeEditorProps = Omit<
  CodeEditorProps,
  | "value"
  | "defaultValue"
  | "onChange"
  | "onBlur"
  | "name"
  | "id"
  | "aria-invalid"
  | "aria-labelledby"
>

export interface FormCodeEditorProps
  extends Omit<FormBaseProps, "controlId">,
    BaseCodeEditorProps {}

/**
 * TanStack Form-bound wrapper around {@link CodeEditor}.
 * Uses `useId()` to scope control and label IDs across multiple forms on one page.
 */
export function FormCodeEditor({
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
}: FormCodeEditorProps) {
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
      <CodeEditor
        id={controlId}
        name={field.name}
        value={field.state.value ?? ""}
        onBlur={field.handleBlur}
        onChange={(nextValue) => field.handleChange(nextValue)}
        aria-invalid={isInvalid}
        aria-label={typeof label === "string" ? label : field.name}
        disabled={disabled}
        {...editorProps}
      />
    </FormBase>
  )
}
