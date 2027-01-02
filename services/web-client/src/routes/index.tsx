import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import { format } from "date-fns"
import {
  ArrowRightIcon,
  CheckCircle2Icon,
  ChevronsUpDownIcon,
  ClipboardCheckIcon,
  ClipboardListIcon,
  ClockIcon,
  LayersIcon,
  ListChecksIcon,
  LogOutIcon,
  MoonIcon,
  ShieldCheckIcon,
  SunIcon,
  UserCheckIcon,
  UsersIcon,
} from "lucide-react"
import { BrandLogo, BrandWordmark } from "@/components/brand/brand"
import { useTheme } from "@/components/theme-provider"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import { Skeleton } from "@/components/ui/skeleton"
import { useAuth } from "@/features/auth/context/auth-context"
import type { Role } from "@/features/auth/types/auth"
import { useUsersQuery } from "@/features/users/hooks/use-users-queries"
import { notify } from "@/lib/notify"
import { requireAuthBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/")({
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: DashboardPage,
})

const ROLE_META: Record<
  Role,
  {
    label: string
    headline: string
    summary: string
  }
> = {
  ADMIN: {
    label: "Admin",
    headline: "Platform administration",
    summary:
      "Manage user accounts, role permissions, verification status, and platform access.",
  },
  CREATOR: {
    label: "Creator",
    headline: "Assessment studio",
    summary:
      "Design coding and MCQ question banks, configure timed assessments, and review submissions.",
  },
  CANDIDATE: {
    label: "Candidate",
    headline: "Assessment workspace",
    summary:
      "Complete assigned evaluations, practice technical challenges, and track your results.",
  },
}

function getInitials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) {
    return "U"
  }
  if (parts.length === 1) {
    return parts[0].slice(0, 2).toUpperCase()
  }
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase()
}

export function DashboardPage() {
  const navigate = useNavigate()
  const { theme, setTheme } = useTheme()
  const { user, isLoggingOut, logout, hasRole } = useAuth()

  const isAdmin = hasRole("ADMIN")
  const isCreator = hasRole("CREATOR")

  const adminStatsQuery = useUsersQuery(
    { page: 0, size: 1, sortBy: "createdAt", sortDir: "desc" },
    isAdmin,
  )

  if (!user) {
    return null
  }

  const isDark =
    theme === "dark" ||
    (theme === "system" &&
      typeof window !== "undefined" &&
      window.matchMedia("(prefers-color-scheme: dark)").matches)

  const roleMeta = ROLE_META[user.role]
  const adminStats = adminStatsQuery.data?.stats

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
      <header className="sticky top-0 z-20 border-b border-border/80 bg-card/85 backdrop-blur-md">
        <div className="mx-auto flex h-16 max-w-6xl items-center justify-between gap-4 px-4 sm:px-6">
          <div className="flex items-center gap-3">
            <Link to="/" className="flex items-center gap-2.5 rounded-xl">
              <BrandLogo size="md" className="rounded-xl" />
              <span className="text-xl leading-none tracking-[-0.04em]">
                <BrandWordmark />
              </span>
            </Link>
            <Badge variant="secondary" className="hidden sm:inline-flex">
              {roleMeta.label}
            </Badge>
          </div>

          <div className="flex items-center gap-2">
            {isAdmin && (
              <Button
                variant="outline"
                size="sm"
                className="rounded-xl"
                nativeButton={false}
                render={<Link to="/admin/users" />}
              >
                <ShieldCheckIcon />
                <span className="hidden sm:inline">Admin Console</span>
              </Button>
            )}

            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              className="rounded-xl"
              aria-label={isDark ? "Switch to light mode" : "Switch to dark mode"}
              onClick={() => setTheme(isDark ? "light" : "dark")}
            >
              {isDark ? <SunIcon /> : <MoonIcon />}
            </Button>

            <DropdownMenu>
              <DropdownMenuTrigger
                render={
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    className="h-9 gap-2 rounded-xl px-2.5"
                  />
                }
              >
                <span className="flex size-6 items-center justify-center rounded-lg bg-primary/15 text-[11px] font-semibold text-primary">
                  {getInitials(user.fullName)}
                </span>
                <span className="hidden max-w-36 truncate text-xs font-medium sm:inline">
                  {user.fullName}
                </span>
                <ChevronsUpDownIcon className="size-3.5 text-muted-foreground" />
              </DropdownMenuTrigger>

              <DropdownMenuContent align="end" className="min-w-60">
                <DropdownMenuGroup>
                  <DropdownMenuLabel className="flex flex-col gap-0.5">
                    <span className="truncate font-medium text-foreground">
                      {user.fullName}
                    </span>
                    <span className="truncate text-xs font-normal text-muted-foreground">
                      {user.email}
                    </span>
                  </DropdownMenuLabel>
                  <DropdownMenuSeparator />
                  {isAdmin && (
                    <DropdownMenuItem
                      onClick={() => void navigate({ to: "/admin/users" })}
                    >
                      <UsersIcon />
                      Manage Users
                    </DropdownMenuItem>
                  )}
                </DropdownMenuGroup>
                <DropdownMenuSeparator />
                <DropdownMenuItem
                  variant="destructive"
                  disabled={isLoggingOut}
                  onClick={() => void handleLogout()}
                >
                  <LogOutIcon />
                  {isLoggingOut ? "Signing out..." : "Sign Out"}
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">
        <div className="flex flex-col gap-4 rounded-2xl border border-border/80 bg-card/90 p-6 shadow-sm backdrop-blur-sm sm:flex-row sm:items-center sm:justify-between">
          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant="default">{roleMeta.label} Workspace</Badge>
              <span className="text-xs text-muted-foreground">
                Signed in as {user.email}
              </span>
            </div>
            <h1 className="font-heading text-2xl font-semibold tracking-tight text-foreground">
              Welcome back, {user.fullName}
            </h1>
            <p className="max-w-2xl text-sm text-muted-foreground">
              {roleMeta.summary}
            </p>
          </div>

          {isAdmin && (
            <div className="flex shrink-0 flex-wrap items-center gap-2">
              <Button
                size="sm"
                className="rounded-xl"
                nativeButton={false}
                render={<Link to="/admin/users" />}
              >
                <UsersIcon />
                Manage Users
                <ArrowRightIcon />
              </Button>
            </div>
          )}
        </div>

        {isAdmin && (
          <section className="space-y-3">
            <div className="flex items-center justify-between">
              <h2 className="font-heading text-base font-semibold text-foreground">
                Platform overview
              </h2>
              <Link
                to="/admin/users"
                className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline"
              >
                Open Users directory
                <ArrowRightIcon className="size-3.5" />
              </Link>
            </div>

            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
              <Link to="/admin/users" className="block">
                <Card
                  size="sm"
                  className="h-full rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0 transition-colors hover:border-primary/40 hover:bg-card"
                >
                  <CardContent className="flex items-start justify-between gap-3">
                    <div className="space-y-1">
                      <p className="text-xs font-medium text-muted-foreground">
                        Total users
                      </p>
                      {adminStatsQuery.isPending ? (
                        <Skeleton className="h-7 w-12 rounded-lg" />
                      ) : (
                        <p className="font-heading text-2xl font-semibold tabular-nums">
                          {adminStats?.total ?? 0}
                        </p>
                      )}
                      <p className="text-xs text-muted-foreground">
                        {adminStats
                          ? `${adminStats.verified} verified · ${adminStats.disabled} disabled`
                          : "View directory"}
                      </p>
                    </div>
                    <span className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-primary/10 ring-1 ring-primary/15">
                      <UsersIcon className="size-4 text-primary" />
                    </span>
                  </CardContent>
                </Card>
              </Link>

              <Link
                to="/admin/users"
                search={{ status: "active" }}
                className="block"
              >
                <Card
                  size="sm"
                  className="h-full rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0 transition-colors hover:border-primary/40 hover:bg-card"
                >
                  <CardContent className="flex items-start justify-between gap-3">
                    <div className="space-y-1">
                      <p className="text-xs font-medium text-muted-foreground">
                        Active accounts
                      </p>
                      {adminStatsQuery.isPending ? (
                        <Skeleton className="h-7 w-12 rounded-lg" />
                      ) : (
                        <p className="font-heading text-2xl font-semibold tabular-nums">
                          {adminStats?.active ?? 0}
                        </p>
                      )}
                      <p className="text-xs text-muted-foreground">
                        Enabled for sign-in
                      </p>
                    </div>
                    <span className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-emerald-500/10 ring-1 ring-emerald-500/20">
                      <UserCheckIcon className="size-4 text-emerald-600 dark:text-emerald-400" />
                    </span>
                  </CardContent>
                </Card>
              </Link>

              <Link
                to="/admin/users"
                search={{ verified: "pending" }}
                className="block"
              >
                <Card
                  size="sm"
                  className="h-full rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0 transition-colors hover:border-primary/40 hover:bg-card"
                >
                  <CardContent className="flex items-start justify-between gap-3">
                    <div className="space-y-1">
                      <p className="text-xs font-medium text-muted-foreground">
                        Pending verification
                      </p>
                      {adminStatsQuery.isPending ? (
                        <Skeleton className="h-7 w-12 rounded-lg" />
                      ) : (
                        <p className="font-heading text-2xl font-semibold tabular-nums">
                          {adminStats?.pending ?? 0}
                        </p>
                      )}
                      <p className="text-xs text-muted-foreground">
                        Awaiting email link
                      </p>
                    </div>
                    <span className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-amber-500/10 ring-1 ring-amber-500/20">
                      <ClockIcon className="size-4 text-amber-600 dark:text-amber-400" />
                    </span>
                  </CardContent>
                </Card>
              </Link>

              <Link
                to="/admin/users"
                search={{ roles: ["ADMIN", "CREATOR"] }}
                className="block"
              >
                <Card
                  size="sm"
                  className="h-full rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0 transition-colors hover:border-primary/40 hover:bg-card"
                >
                  <CardContent className="flex items-start justify-between gap-3">
                    <div className="space-y-1">
                      <p className="text-xs font-medium text-muted-foreground">
                        Admins &amp; Creators
                      </p>
                      {adminStatsQuery.isPending ? (
                        <Skeleton className="h-7 w-12 rounded-lg" />
                      ) : (
                        <p className="font-heading text-2xl font-semibold tabular-nums">
                          {(adminStats?.admins ?? 0) +
                            (adminStats?.creators ?? 0)}
                        </p>
                      )}
                      <p className="text-xs text-muted-foreground">
                        {adminStats
                          ? `${adminStats.admins} admin · ${adminStats.creators} creator`
                          : "Privileged access"}
                      </p>
                    </div>
                    <span className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-primary/10 ring-1 ring-primary/15">
                      <ShieldCheckIcon className="size-4 text-primary" />
                    </span>
                  </CardContent>
                </Card>
              </Link>
            </div>
          </section>
        )}

        <div className="grid gap-4 lg:grid-cols-2">
          {isAdmin && (
            <>
              <RoleFeatureCard
                title="User Management"
                description="Provision accounts, assign roles, verify emails, and manage bulk access."
                icon={<UsersIcon className="size-4 text-primary" />}
                action={
                  <Button
                    size="sm"
                    variant="outline"
                    className="rounded-xl"
                    nativeButton={false}
                    render={<Link to="/admin/users" />}
                  >
                    Open Users
                    <ArrowRightIcon />
                  </Button>
                }
              />
              <RoleFeatureCard
                title="MCQ Bank"
                description="Organize topics and author multiple-choice questions with rich markdown and media."
                icon={<ListChecksIcon className="size-4 text-primary" />}
                action={
                  <Button
                    size="sm"
                    variant="outline"
                    className="rounded-xl"
                    nativeButton={false}
                    render={<Link to="/admin/mcqs" />}
                  >
                    Open MCQ Bank
                    <ArrowRightIcon />
                  </Button>
                }
              />
              <RoleFeatureCard
                title="Assessments"
                description="Assemble timed assessments, invite candidates, and monitor active attempts."
                icon={<ClipboardListIcon className="size-4 text-primary" />}
                action={
                  <Button
                    size="sm"
                    variant="outline"
                    className="rounded-xl"
                    nativeButton={false}
                    render={<Link to="/admin/assessments" />}
                  >
                    Open Assessments
                    <ArrowRightIcon />
                  </Button>
                }
              />
            </>
          )}

          {!isAdmin && !isCreator && (
            <Card className="rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0">
              <CardHeader className="pb-3">
                <div className="flex items-center justify-between gap-2">
                  <CardTitle className="flex items-center gap-2 text-base font-medium">
                    <ClipboardCheckIcon className="size-4 text-primary" />
                    Assigned Assessments
                  </CardTitle>
                  <Badge variant="secondary">Active</Badge>
                </div>
                <CardDescription>
                  Launch active technical evaluations and timed MCQ rounds.
                </CardDescription>
              </CardHeader>
              <CardContent>
                <Button
                  type="button"
                  size="sm"
                  className="gap-1.5 rounded-xl"
                  nativeButton={false}
                  render={<Link to="/attempts" />}
                >
                  View Invited Assessments
                  <ArrowRightIcon className="size-3.5" />
                </Button>
              </CardContent>
            </Card>
          )}

          <Card className="rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0">
            <CardHeader className="pb-3">
              <div className="flex items-center justify-between gap-2">
                <CardTitle className="flex items-center gap-2 text-base font-medium">
                  <LayersIcon className="size-4 text-primary" />
                  Account summary
                </CardTitle>
                <Badge variant={user.emailVerified ? "secondary" : "outline"}>
                  <CheckCircle2Icon className="size-3 text-emerald-600 dark:text-emerald-400" />
                  {user.emailVerified ? "Verified" : "Pending"}
                </Badge>
              </div>
              <CardDescription>
                Current session and security status.
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-2.5 text-sm">
              <div className="flex items-center justify-between border-b border-border/60 pb-2">
                <span className="text-muted-foreground">Role</span>
                <span className="font-medium">{roleMeta.label}</span>
              </div>
              <div className="flex items-center justify-between border-b border-border/60 pb-2">
                <span className="text-muted-foreground">Status</span>
                <span className="font-medium">
                  {user.enabled ? "Active" : "Disabled"}
                </span>
              </div>
              <div className="flex items-center justify-between pb-1">
                <span className="text-muted-foreground">Joined</span>
                <span className="font-medium">
                  {format(new Date(user.createdAt), "MMM d, yyyy")}
                </span>
              </div>
            </CardContent>
          </Card>
        </div>
      </main>
    </div>
  )
}

interface RoleFeatureCardProps {
  title: string
  description: string
  icon: React.ReactNode
  action: React.ReactNode
}

function RoleFeatureCard({
  title,
  description,
  icon,
  action,
}: RoleFeatureCardProps) {
  return (
    <Card className="flex flex-col justify-between rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0">
      <CardHeader>
        <div className="flex items-center justify-between gap-2">
          <span className="flex size-8 items-center justify-center rounded-xl bg-primary/10 ring-1 ring-primary/15">
            {icon}
          </span>
          <Badge variant="default">Active</Badge>
        </div>
        <CardTitle className="pt-2 text-base font-medium">{title}</CardTitle>
        <CardDescription>{description}</CardDescription>
      </CardHeader>
      <CardContent className="pt-0">{action}</CardContent>
    </Card>
  )
}
