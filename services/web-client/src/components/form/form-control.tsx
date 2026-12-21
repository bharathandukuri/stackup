import type { ComponentProps, ReactNode } from "react"
import { cn } from "cn"
import { Input } from "@/components/ui/input"
import {
  InputGroup,
  InputGroupAddon,
  InputGroupInput,
} from "@/components/ui/input-group"

export interface FormControlAddons {
  startAddon?: ReactNode
  endAddon?: ReactNode
  inputGroupClassName?: string
  inputClassName?: string
}

type BaseInputProps = Omit<ComponentProps<"input">, "size">

interface FormControlInputProps extends BaseInputProps, FormControlAddons {}

/**
 * Renders either a plain Input or an InputGroup with leading/trailing addons.
 */
export function FormControlInput({
  startAddon,
  endAddon,
  inputGroupClassName,
  inputClassName,
  className,
  ...inputProps
}: FormControlInputProps) {
  if (!startAddon && !endAddon) {
    return (
      <Input
        className={cn(className, inputClassName)}
        {...inputProps}
      />
    )
  }

  return (
    <InputGroup className={cn(inputGroupClassName)}>
      {startAddon && (
        <InputGroupAddon align="inline-start">{startAddon}</InputGroupAddon>
      )}
      <InputGroupInput
        className={cn(className, inputClassName)}
        {...inputProps}
      />
      {endAddon && (
        <InputGroupAddon align="inline-end">{endAddon}</InputGroupAddon>
      )}
    </InputGroup>
  )
}
