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

export const Route = createFileRoute("/terms")({
  component: TermsPage,
})

function TermsPage() {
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
          <CardTitle className="text-xl">Terms of Service</CardTitle>
          <CardDescription>
            Last updated: December 2026 · {BRAND.name}
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4 text-sm leading-relaxed text-muted-foreground">
          <section className="space-y-1">
            <h2 className="font-medium text-foreground">
              1. Acceptable Use &amp; Integrity
            </h2>
            <p>
              By accessing this self-hosted {BRAND.name} instance, you agree to
              complete technical assessments honestly, submit your own work, and
              respect platform security boundaries.
            </p>
          </section>

          <section className="space-y-1">
            <h2 className="font-medium text-foreground">
              2. Accounts &amp; Access Control
            </h2>
            <p>
              You are responsible for keeping your credentials confidential.
              Instance administrators may adjust roles or disable accounts to
              protect assessment integrity.
            </p>
          </section>

          <section className="space-y-1">
            <h2 className="font-medium text-foreground">
              3. Instance Administration
            </h2>
            <p>
              Because {BRAND.name} is self-hosted, your organization or platform
              administrator governs availability, assessment rules, and account
              retention for this deployment.
            </p>
          </section>
        </CardContent>
      </Card>
    </div>
  )
}
