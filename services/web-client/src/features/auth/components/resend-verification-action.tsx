import { useEffect, useState } from "react"
import { AlertCircleIcon, SendIcon } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Spinner } from "@/components/ui/spinner"
import { useResendVerificationMutation } from "@/features/auth/hooks/use-auth-queries"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const RESEND_COOLDOWN_SECONDS = 30

interface ResendVerificationActionProps {
  email: string
  variant?: "outline" | "secondary" | "default"
  size?: "default" | "sm" | "lg"
  className?: string
}

export function ResendVerificationAction({
  email,
  variant = "outline",
  size = "default",
  className,
}: ResendVerificationActionProps) {
  const resendMutation = useResendVerificationMutation()
  const [cooldownSeconds, setCooldownSeconds] = useState(0)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)

  useEffect(() => {
    if (cooldownSeconds <= 0) {
      return
    }
    const timer = window.setInterval(() => {
      setCooldownSeconds((prev) => (prev <= 1 ? 0 : prev - 1))
    }, 1000)
    return () => window.clearInterval(timer)
  }, [cooldownSeconds])

  const handleResend = async () => {
    const trimmed = email.trim()
    if (!trimmed || cooldownSeconds > 0) {
      return
    }
    setErrorMessage(null)
    try {
      await resendMutation.mutateAsync({ email: trimmed })
      setCooldownSeconds(RESEND_COOLDOWN_SECONDS)
      notify.success("Verification email sent", {
        description: "Check your inbox or spam folder.",
      })
    } catch (error) {
      const parsed = parseApiError(error)
      if (
        parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
        parsed.status === 429
      ) {
        if (parsed.retryAfterSeconds && parsed.retryAfterSeconds > 0) {
          setCooldownSeconds(parsed.retryAfterSeconds)
        }
        setErrorMessage(formatRateLimitMessage(parsed))
        return
      }
      setErrorMessage(parsed.message)
    }
  }

  return (
    <div className="space-y-2.5">
      <Button
        type="button"
        variant={variant}
        size={size}
        className={className}
        disabled={resendMutation.isPending || cooldownSeconds > 0 || !email.trim()}
        onClick={() => void handleResend()}
      >
        {resendMutation.isPending ? <Spinner /> : <SendIcon />}
        {resendMutation.isPending
          ? "Sending..."
          : cooldownSeconds > 0
            ? `Resend available in ${cooldownSeconds}s`
            : "Resend verification email"}
      </Button>

      {errorMessage && (
        <p
          role="alert"
          className="flex items-start gap-1.5 text-xs leading-relaxed text-destructive"
        >
          <AlertCircleIcon className="mt-0.5 size-3.5 shrink-0" />
          <span>{errorMessage}</span>
        </p>
      )}
    </div>
  )
}
