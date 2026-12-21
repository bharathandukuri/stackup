import { createFormHook } from "@tanstack/react-form"
import { fieldContext, formContext } from "./form-context"
import { FormInput } from "./form-input"
import { FormNumber } from "./form-number"
import { FormSubmitButton } from "./form-submit-button"

export const { useAppForm, withForm, withFieldGroup, useTypedAppFormContext } =
  createFormHook({
    fieldContext,
    formContext,
    fieldComponents: {
      Input: FormInput,
      Number: FormNumber,
    },
    formComponents: {
      SubmitButton: FormSubmitButton,
    },
  })
