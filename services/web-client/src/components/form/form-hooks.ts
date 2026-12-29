import { createFormHook } from "@tanstack/react-form"
import { fieldContext, formContext } from "./form-context"
import { FormCodeEditor } from "./form-code-editor"
import { FormImageInput } from "./form-image-input"
import { FormInput } from "./form-input"
import { FormMarkdownEditor } from "./form-markdown-editor"
import { FormNumber } from "./form-number"
import { FormSubmitButton } from "./form-submit-button"

export const { useAppForm, withForm, withFieldGroup, useTypedAppFormContext } =
  createFormHook({
    fieldContext,
    formContext,
    fieldComponents: {
      CodeEditor: FormCodeEditor,
      Input: FormInput,
      Number: FormNumber,
      ImageInput: FormImageInput,
      MarkdownEditor: FormMarkdownEditor,
    },
    formComponents: {
      SubmitButton: FormSubmitButton,
    },
  })
