import { Link, Navigate, createFileRoute, useNavigate } from "@tanstack/react-router"
import { LogOutIcon, UsersIcon } from "lucide-react"
import { BrandMark } from "@/components/brand/brand"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { Spinner } from "@/components/ui/spinner"
import { useAuth } from "@/features/auth/context/auth-context"
import { notify } from "@/lib/notify"

export const Route = createFileRoute("/")({
  component: DashboardPage,
})

function DashboardPage() {
  const navigate = useNavigate()
  const { user, isAuthenticated, isLoggingOut, logout, hasRole } = useAuth()

  if (!isAuthenticated || !user) {
    return <Navigate to="/login" replace />
  }

  const handleLogout = async () => {
    try {
      await logout()
      notify.success("Signed out", {
        description: "Your session has ended.",
      })
    } finally {
      await navigate({ to: "/login", replace: true })
    }
  }

  return (
    <div className="min-h-screen">
      <header className="border-b border-border bg-card/75 backdrop-blur-md">
        <div className="mx-auto flex max-w-4xl items-center justify-between gap-4 px-6 py-3.5">
          <BrandMark layout="horizontal" showTagline={false} size="sm" />

          <div className="flex items-center gap-3">
            <Badge variant="secondary">{user.role}</Badge>
            <Button
              type="button"
              variant="outline"
              size="sm"
              disabled={isLoggingOut}
              onClick={() => void handleLogout()}
            >
              {isLoggingOut ? <Spinner /> : <LogOutIcon />}
              Sign Out
            </Button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-4xl space-y-6 px-6 py-10">
        <Card>
          <CardHeader>
            <CardTitle className="text-xl">Dashboard</CardTitle>
            <CardDescription>Welcome back, {user.fullName}.</CardDescription>
          </CardHeader>
          <CardContent className="space-y-3 text-sm">
            <div className="flex items-center justify-between border-b border-border pb-2.5">
              <span className="text-muted-foreground">Email</span>
              <span className="font-medium">{user.email}</span>
            </div>
            <div className="flex items-center justify-between border-b border-border pb-2.5">
              <span className="text-muted-foreground">Role</span>
              <span className="font-medium">{user.role}</span>
            </div>
            <div className="flex items-center justify-between">
              <span className="text-muted-foreground">Status</span>
              <span className="font-medium">
                {user.enabled ? "Active" : "Disabled"}
              </span>
            </div>

            {hasRole("ADMIN") && (
              <div className="pt-3">
                <Link
                  to="/admin/users"
                  className="inline-flex items-center gap-1.5 text-sm font-medium text-primary underline-offset-4 hover:underline"
                >
                  <UsersIcon className="size-4" />
                  Manage users
                </Link>
              </div>
            )}
          </CardContent>
        </Card>
      </main>
    </div>
  )
}
