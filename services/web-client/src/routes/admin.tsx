import {
  Link,
  Outlet,
  createFileRoute,
  useNavigate,
  useRouterState,
} from "@tanstack/react-router"
import {
  ChevronsUpDownIcon,
  ClipboardListIcon,
  KeyRoundIcon,
  LayoutDashboardIcon,
  ListChecksIcon,
  LogOutIcon,
  MoonIcon,
  SunIcon,
  UsersIcon,
} from "lucide-react"
import { BrandLogo, BrandWordmark } from "@/components/brand/brand"
import { useTheme } from "@/components/theme-provider"
import { Badge } from "@/components/ui/badge"
import {
  Breadcrumb,
  BreadcrumbItem,
  BreadcrumbLink,
  BreadcrumbList,
  BreadcrumbPage,
  BreadcrumbSeparator,
} from "@/components/ui/breadcrumb"
import { Button } from "@/components/ui/button"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import { Separator } from "@/components/ui/separator"
import {
  Sidebar,
  SidebarContent,
  SidebarFooter,
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarInset,
  SidebarMenu,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarProvider,
  SidebarRail,
  SidebarSeparator,
  SidebarTrigger,
} from "@/components/ui/sidebar"
import { AccessDeniedScreen } from "@/features/auth/components/auth-route-screens"
import { useAuth } from "@/features/auth/context/auth-context"
import { notify } from "@/lib/notify"
import { requireAuthBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/admin")({
  beforeLoad: async ({ context, location }) => {
    const user = await requireAuthBeforeLoad(context.queryClient, location)
    return { isForbidden: user.role !== "ADMIN" }
  },
  component: AdminRouteLayout,
})

const ADMIN_NAV_ITEMS = [
  {
    title: "Users",
    to: "/admin/users" as const,
    icon: UsersIcon,
  },
  {
    title: "MCQs",
    to: "/admin/mcqs" as const,
    icon: ListChecksIcon,
  },
  {
    title: "Assessments",
    to: "/admin/assessments" as const,
    icon: ClipboardListIcon,
  },
] as const

const SECTION_LABELS: Record<string, string> = {
  "/admin/users": "Users",
  "/admin/mcqs": "MCQs",
  "/admin/assessments": "Assessments",
}

function getAdminSectionLabel(pathname: string) {
  if (SECTION_LABELS[pathname]) {
    return SECTION_LABELS[pathname]
  }
  if (pathname.startsWith("/admin/assessments/new")) {
    return "New Assessment"
  }
  if (pathname.startsWith("/admin/assessments/")) {
    return "Assessment"
  }
  if (pathname.startsWith("/admin/assessments")) {
    return "Assessments"
  }
  if (pathname.startsWith("/admin/mcqs/new")) {
    return "New MCQ"
  }
  if (pathname.startsWith("/admin/mcqs/") && pathname.endsWith("/edit")) {
    return "Edit MCQ"
  }
  if (pathname.startsWith("/admin/mcqs")) {
    return "MCQs"
  }
  if (pathname.startsWith("/admin/users")) {
    return "Users"
  }
  return null
}

function getInitials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) {
    return "A"
  }
  if (parts.length === 1) {
    return parts[0].slice(0, 2).toUpperCase()
  }
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase()
}

function AdminRouteLayout() {
  const { isForbidden } = Route.useRouteContext()

  if (isForbidden) {
    return <AccessDeniedScreen />
  }

  return <AdminShell />
}

function AdminShell() {
  const navigate = useNavigate()
  const { theme, setTheme } = useTheme()
  const { user, isLoggingOut, logout } = useAuth()
  const pathname = useRouterState({
    select: (state) => state.location.pathname,
  })
  const currentSection = getAdminSectionLabel(pathname) ?? "Overview"

  const isDark =
    theme === "dark" ||
    (theme === "system" &&
      typeof window !== "undefined" &&
      window.matchMedia("(prefers-color-scheme: dark)").matches)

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
    <SidebarProvider>
      <Sidebar
        collapsible="icon"
        variant="floating"
        className="[&_[data-slot=sidebar-inner]]:rounded-2xl [&_[data-slot=sidebar-inner]]:border [&_[data-slot=sidebar-inner]]:border-border/80 [&_[data-slot=sidebar-inner]]:bg-card/90 [&_[data-slot=sidebar-inner]]:shadow-sm [&_[data-slot=sidebar-inner]]:ring-0 [&_[data-slot=sidebar-inner]]:backdrop-blur-md"
      >
        <SidebarHeader className="h-16 justify-center px-3 py-0 group-data-[collapsible=icon]:px-1">
          <SidebarMenu>
            <SidebarMenuItem>
              <SidebarMenuButton
                size="lg"
                render={<Link to="/admin/users" />}
                tooltip="StackUp"
                className="h-12 gap-3 rounded-xl px-2 hover:bg-muted/60 group-data-[collapsible=icon]:mx-auto group-data-[collapsible=icon]:size-10! group-data-[collapsible=icon]:justify-center group-data-[collapsible=icon]:p-0!"
              >
                <BrandLogo
                  size="lg"
                  className="size-10! rounded-xl group-data-[collapsible=icon]:size-8! group-data-[collapsible=icon]:rounded-lg"
                />
                <span className="truncate text-2xl leading-none tracking-[-0.045em] group-data-[collapsible=icon]:hidden">
                  <BrandWordmark />
                </span>
              </SidebarMenuButton>
            </SidebarMenuItem>
          </SidebarMenu>
        </SidebarHeader>

        <SidebarSeparator className="mx-3" />

        <SidebarContent>
          <SidebarGroup>
            <SidebarGroupLabel>Administration</SidebarGroupLabel>
            <SidebarGroupContent>
              <SidebarMenu>
                {ADMIN_NAV_ITEMS.map((item) => {
                  const isActive =
                    pathname === item.to || pathname.startsWith(`${item.to}/`)
                  return (
                    <SidebarMenuItem key={item.to}>
                      <SidebarMenuButton
                        isActive={isActive}
                        tooltip={item.title}
                        render={<Link to={item.to} />}
                        className="rounded-xl data-active:bg-primary/12 data-active:font-medium data-active:text-primary"
                      >
                        <item.icon />
                        <span>{item.title}</span>
                      </SidebarMenuButton>
                    </SidebarMenuItem>
                  )
                })}
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>

          <SidebarGroup>
            <SidebarGroupLabel>Workspace</SidebarGroupLabel>
            <SidebarGroupContent>
              <SidebarMenu>
                <SidebarMenuItem>
                  <SidebarMenuButton
                    tooltip="User Dashboard"
                    render={<Link to="/" />}
                    className="rounded-xl"
                  >
                    <LayoutDashboardIcon />
                    <span>User Dashboard</span>
                  </SidebarMenuButton>
                </SidebarMenuItem>
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>
        </SidebarContent>

        <SidebarSeparator className="mx-3" />

        <SidebarFooter className="p-2">
          <SidebarMenu>
            <SidebarMenuItem>
              <DropdownMenu>
                <DropdownMenuTrigger
                  render={
                    <SidebarMenuButton
                      size="lg"
                      tooltip={user?.fullName ?? "Account"}
                      className="rounded-xl data-[popup-open]:bg-sidebar-accent data-[popup-open]:text-sidebar-accent-foreground"
                    />
                  }
                >
                  <span className="flex size-8 shrink-0 items-center justify-center rounded-xl bg-primary/15 text-xs font-semibold text-primary ring-1 ring-primary/20">
                    {getInitials(user?.fullName ?? "Admin")}
                  </span>
                  <div className="grid flex-1 text-left text-xs leading-tight">
                    <span className="truncate font-medium text-foreground">
                      {user?.fullName ?? "Admin"}
                    </span>
                    <span className="truncate text-muted-foreground">
                      {user?.email}
                    </span>
                  </div>
                  <ChevronsUpDownIcon className="ml-auto size-4 text-muted-foreground" />
                </DropdownMenuTrigger>

                <DropdownMenuContent
                  side="top"
                  align="start"
                  className="min-w-60"
                >
                  <DropdownMenuGroup>
                    <DropdownMenuLabel className="flex items-center justify-between gap-2">
                      <span className="truncate">{user?.email}</span>
                      <Badge variant="secondary" className="h-4 px-1.5 text-[10px]">
                        {user?.role}
                      </Badge>
                    </DropdownMenuLabel>
                    <DropdownMenuSeparator />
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
            </SidebarMenuItem>
          </SidebarMenu>
        </SidebarFooter>

        <SidebarRail />
      </Sidebar>

      <SidebarInset className="bg-transparent">
        <div className="mx-auto w-full max-w-6xl px-4 pt-2 sm:px-6">
          <header className="sticky top-2 z-20 flex h-14 shrink-0 items-center justify-between gap-4 rounded-2xl border border-border/80 bg-card/90 px-4 shadow-sm backdrop-blur-md">
            <div className="flex items-center gap-2.5">
              <SidebarTrigger className="-ml-1 rounded-xl" />
              <Separator orientation="vertical" className="h-4" />
              <Breadcrumb>
                <BreadcrumbList>
                  <BreadcrumbItem className="hidden sm:inline-flex">
                    <BreadcrumbLink render={<Link to="/admin/users" />}>
                      Admin
                    </BreadcrumbLink>
                  </BreadcrumbItem>
                  <BreadcrumbSeparator className="hidden sm:inline-flex" />
                  <BreadcrumbItem>
                    <BreadcrumbPage>{currentSection}</BreadcrumbPage>
                  </BreadcrumbItem>
                </BreadcrumbList>
              </Breadcrumb>
            </div>

            <div className="flex items-center gap-2">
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
            </div>
          </header>
        </div>

        <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-6 sm:px-6">
          <Outlet />
        </main>
      </SidebarInset>
    </SidebarProvider>
  )
}
