import { Link } from "@tanstack/react-router"
import { Separator } from "@/components/ui/separator"

interface AuthFooterProps {
  prompt: string
  actionLabel: string
  actionTo: "/login" | "/register"
  actionSearch?: Record<string, string>
  showLegal?: boolean
}

export function AuthFooter({
  prompt,
  actionLabel,
  actionTo,
  actionSearch,
  showLegal = false,
}: AuthFooterProps) {
  return (
    <div className="space-y-4 text-center">
      <p className="text-sm text-muted-foreground">
        {prompt}{" "}
        <Link
          to={actionTo}
          search={actionSearch as never}
          className="font-medium text-primary underline-offset-4 hover:underline"
        >
          {actionLabel}
        </Link>
      </p>

      {showLegal && (
        <>
          <Separator className="bg-border/60" />

          <p className="px-2 text-xs leading-relaxed text-muted-foreground/75">
            By creating an account, you agree to our{" "}
            <Link
              to="/terms"
              className="text-muted-foreground underline underline-offset-4 transition-colors hover:text-foreground"
            >
              Terms of Service
            </Link>{" "}
            and{" "}
            <Link
              to="/privacy"
              className="text-muted-foreground underline underline-offset-4 transition-colors hover:text-foreground"
            >
              Privacy Policy
            </Link>
            .
          </p>
        </>
      )}
    </div>
  )
}
