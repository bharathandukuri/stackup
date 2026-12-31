import { useEffect, useMemo, useState } from "react"
import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import { format } from "date-fns"
import {
  ArrowRightIcon,
  CheckCircle2Icon,
  ChevronsUpDownIcon,
  ClipboardCheckIcon,
  ClockIcon,
  FileCode2Icon,
  FolderKanbanIcon,
  ImageIcon,
  KeyRoundIcon,
  LayersIcon,
  LogOutIcon,
  MoonIcon,
  ShieldCheckIcon,
  SparklesIcon,
  SunIcon,
  TrophyIcon,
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
import { ImageInput } from "@/components/ui/image-input"
import { MarkdownEditor } from "@/components/ui/markdown-editor"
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

function DashboardPage() {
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
                  <DropdownMenuItem
                    onClick={() => void navigate({ to: "/change-password" })}
                  >
                    <KeyRoundIcon />
                    Change Password
                  </DropdownMenuItem>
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

          <div className="flex shrink-0 flex-wrap items-center gap-2">
            {isAdmin && (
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
            )}
            <Button
              variant="outline"
              size="sm"
              className="rounded-xl"
              nativeButton={false}
              render={<Link to="/change-password" />}
            >
              <KeyRoundIcon />
              Change Password
            </Button>
          </div>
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

        <div className="grid gap-4 lg:grid-cols-3">
          {isAdmin && (
            <RoleFeatureCard
              badge="Active"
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
          )}

          {(isCreator || isAdmin) && (
            <>
              <RoleFeatureCard
                badge="Planned"
                title="Question Bank"
                description="Author coding challenges, test cases, and multiple-choice questions."
                icon={<FileCode2Icon className="size-4 text-primary" />}
              />
              <RoleFeatureCard
                badge="Planned"
                title="Assessments & Reviews"
                description="Assemble timed tests, invite candidates, and evaluate submissions."
                icon={<FolderKanbanIcon className="size-4 text-primary" />}
              />
            </>
          )}

          {!isAdmin && !isCreator && (
            <>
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
              <RoleFeatureCard
                badge="Planned"
                title="Practice Challenges"
                description="Sharpen problem-solving skills with self-paced practice scenarios."
                icon={<SparklesIcon className="size-4 text-primary" />}
              />
              <RoleFeatureCard
                badge="Planned"
                title="Completed Results"
                description="Review scores, test-case breakdowns, and submission history."
                icon={<TrophyIcon className="size-4 text-primary" />}
              />
            </>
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

        <ImageInputSampleCard />

        <MarkdownEditorSampleCard />
      </main>
    </div>
  )
}

function ImageInputSampleCard() {
  const [imageFile, setImageFile] = useState<File | null>(null)

  const previewUrl = useMemo(
    () => (imageFile ? URL.createObjectURL(imageFile) : null),
    [imageFile],
  )

  useEffect(() => {
    if (!previewUrl) {
      return
    }
    return () => {
      URL.revokeObjectURL(previewUrl)
    }
  }, [previewUrl])

  return (
    <Card className="rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0">
      <CardHeader className="pb-3">
        <div className="flex items-center justify-between gap-2">
          <CardTitle className="flex items-center gap-2 text-base font-medium">
            <ImageIcon className="size-4 text-primary" />
            Image Input Sample
          </CardTitle>
          <Badge variant="outline">react-photo-editor</Badge>
        </div>
        <CardDescription>
          Select or drop an image to open the photo editor and save the updated
          file into the input state.
        </CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        <ImageInput value={imageFile} onChange={setImageFile} />

        {imageFile && previewUrl && (
          <div className="flex flex-col gap-3 rounded-2xl border border-border/70 bg-muted/25 p-3 sm:flex-row sm:items-center">
            <img
              src={previewUrl}
              alt={imageFile.name}
              className="h-24 w-36 shrink-0 rounded-xl border border-border/70 bg-background object-contain"
            />
            <div className="min-w-0 space-y-1 text-xs">
              <p className="truncate font-medium text-foreground">
                {imageFile.name}
              </p>
              <p className="text-muted-foreground">
                Type: <span className="font-mono">{imageFile.type}</span>
              </p>
              <p className="text-muted-foreground tabular-nums">
                Size: {Math.round(imageFile.size / 1024)} KB ({imageFile.size}{" "}
                bytes)
              </p>
            </div>
          </div>
        )}
      </CardContent>
    </Card>
  )
}

const SAMPLE_MARKDOWN = `## Binary Search Complexity

Given a sorted array of $n$ elements, binary search halves the search space each iteration in $O(\\log n)$ time:

$$
T(n) = T\\left(\\frac{n}{2}\\right) + O(1) \\implies T(n) = \\Theta(\\log n)
$$

\`\`\`ts
function binarySearch(nums: number[], target: number): number {
  let lo = 0, hi = nums.length - 1
  while (lo <= hi) {
    const mid = lo + Math.floor((hi - lo) / 2)
    if (nums[mid] === target) return mid
    if (nums[mid] < target) lo = mid + 1
    else hi = mid - 1
  }
  return -1
}
\`\`\`

> **Tip:** Compute \`lo + Math.floor((hi - lo) / 2)\` to avoid overflow.

| Case | Time | Space |
| :--- | :--- | :--- |
| Best | $O(1)$ | $O(1)$ |
| Average / Worst | $O(\\log n)$ | $O(1)$ |

- [x] Sorted input required
- [ ] Unsorted input supported`

function MarkdownEditorSampleCard() {
  const [markdown, setMarkdown] = useState(SAMPLE_MARKDOWN)

  return (
    <Card className="rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0">
      <CardHeader className="pb-3">
        <div className="flex items-center justify-between gap-2">
          <CardTitle className="flex items-center gap-2 text-base font-medium">
            <FileCode2Icon className="size-4 text-primary" />
            Markdown &amp; Math Editor Sample
          </CardTitle>
          <Badge variant="outline">typeset · KaTeX · Shiki</Badge>
        </div>
        <CardDescription>
          Switch between Write, Split, and Preview modes with full GFM, KaTeX
          math, and syntax-highlighted code blocks.
        </CardDescription>
      </CardHeader>
      <CardContent>
        <MarkdownEditor
          value={markdown}
          onChange={setMarkdown}
          editorHeightClassName="h-[380px]"
        />
      </CardContent>
    </Card>
  )
}

interface RoleFeatureCardProps {
  title: string
  description: string
  badge: string
  icon: React.ReactNode
  action?: React.ReactNode
}

function RoleFeatureCard({
  title,
  description,
  badge,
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
          <Badge variant={badge === "Active" ? "default" : "outline"}>
            {badge}
          </Badge>
        </div>
        <CardTitle className="pt-2 text-base font-medium">{title}</CardTitle>
        <CardDescription>{description}</CardDescription>
      </CardHeader>
      {action && <CardContent className="pt-0">{action}</CardContent>}
    </Card>
  )
}
