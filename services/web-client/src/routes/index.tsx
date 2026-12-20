import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import { KeyRoundIcon, LogOutIcon, ShieldCheckIcon } from "lucide-react"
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
import { requireAuthBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/")({
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: DashboardPage,
})

function DashboardPage() {
  const navigate = useNavigate()
  const { user, isLoggingOut, logout, hasRole } = useAuth()

  if (!user) {
    return null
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

            <div className="flex flex-wrap gap-2 pt-3">
              {hasRole("ADMIN") && (
                <Button
                  variant="outline"
                  size="sm"
                  nativeButton={false}
                  render={<Link to="/admin/users" />}
                >
                  <ShieldCheckIcon />
                  Open Admin Dashboard
                </Button>
              )}
              <Button
                variant="outline"
                size="sm"
                nativeButton={false}
                render={<Link to="/change-password" />}
              >
                <KeyRoundIcon />
                Change Password
              </Button>
            </div>
          </CardContent>
        </Card>
      </main>
    </div>
  )
}
