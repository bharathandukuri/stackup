import { useId } from "react"

interface HoneypotFieldProps {
  value: string
  onChange: (value: string) => void
}

/**
 * Off-screen trap input ignored by users and assistive technology to catch naive form bots.
 */
export function HoneypotField({ value, onChange }: HoneypotFieldProps) {
  const inputId = useId()

  return (
    <div
      aria-hidden="true"
      className="pointer-events-none fixed -left-[9999px] top-0 h-0 w-0 overflow-hidden opacity-0"
    >
      <label htmlFor={inputId}>Website</label>
      <input
        id={inputId}
        name="website"
        type="text"
        tabIndex={-1}
        autoComplete="off"
        value={value}
        onChange={(event) => onChange(event.target.value)}
      />
    </div>
  )
}
