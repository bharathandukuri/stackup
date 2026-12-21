import { Link, createFileRoute } from "@tanstack/react-router"
import { ArrowLeftIcon } from "lucide-react"
import { BrandMark } from "@/components/brand/brand"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { BRAND } from "@/config/brand"

export const Route = createFileRoute("/privacy")({
  component: PrivacyPage,
})

function PrivacyPage() {
  return (
    <div className="mx-auto flex min-h-screen max-w-2xl flex-col justify-center gap-6 px-4 py-12">
      <div className="flex items-center justify-between">
        <BrandMark layout="horizontal" showTagline={false} size="sm" />
        <Link
          to="/login"
          className="inline-flex items-center gap-1.5 text-sm font-medium text-muted-foreground transition-colors hover:text-foreground"
        >
          <ArrowLeftIcon className="size-4" />
          Back to login
        </Link>
      </div>

      <Card>
        <CardHeader>
          <CardTitle className="text-xl">Privacy Policy</CardTitle>
          <CardDescription>
            Last updated: December 2026 · {BRAND.name}
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4 text-sm leading-relaxed text-muted-foreground">
          <section className="space-y-1">
            <h2 className="font-medium text-foreground">
              1. Information Stored
            </h2>
            <p>
              {BRAND.name} stores account details (name, email address, hashed
              password, role, and account status) alongside assessment activity
              managed on this server.
            </p>
          </section>

          <section className="space-y-1">
            <h2 className="font-medium text-foreground">
              2. Authentication Cookies
            </h2>
            <p>
              Sign-in sessions use an essential, HttpOnly refresh cookie to keep
              you authenticated securely without storing long-lived tokens in
              browser local storage.
            </p>
          </section>

          <section className="space-y-1">
            <h2 className="font-medium text-foreground">
              3. Self-Hosted Data Ownership
            </h2>
            <p>
              All data remains under the control of the operator hosting this{" "}
              {BRAND.name} deployment and is not shared with third-party hosting
              services by default.
            </p>
          </section>
        </CardContent>
      </Card>
    </div>
  )
}
