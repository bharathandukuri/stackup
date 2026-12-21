import type { ReactNode } from "react"
import {
  ClockIcon,
  ShieldCheckIcon,
  UserCheckIcon,
  UsersIcon,
} from "lucide-react"
import { Card, CardContent } from "@/components/ui/card"
import { Skeleton } from "@/components/ui/skeleton"
import type { UserStats } from "@/features/users/api/users-api"
import { cn } from "cn"

export type UserQuickFilterKey = "all" | "active" | "pending" | "privileged"

interface StatCardItem {
  key: UserQuickFilterKey
  label: string
  value: number
  hint: string
  icon: ReactNode
  iconBg: string
}

interface UserStatsStripProps {
  stats?: UserStats
  isLoading: boolean
  activeFilter: UserQuickFilterKey
  onSelectFilter: (key: UserQuickFilterKey) => void
}

/**
 * Interactive KPI cards summarizing platform users and acting as 1-click quick filters.
 */
export function UserStatsStrip({
  stats,
  isLoading,
  activeFilter,
  onSelectFilter,
}: UserStatsStripProps) {
  const total = stats?.total ?? 0
  const activeCount = stats?.active ?? 0
  const disabledCount = stats?.disabled ?? 0
  const verifiedCount = stats?.verified ?? 0
  const pendingCount = stats?.pending ?? 0
  const adminCount = stats?.admins ?? 0
  const creatorCount = stats?.creators ?? 0

  const items: StatCardItem[] = [
    {
      key: "all",
      label: "Total users",
      value: total,
      hint: `${verifiedCount} verified · ${disabledCount} disabled`,
      icon: <UsersIcon className="size-4 text-primary" />,
      iconBg: "bg-primary/10 ring-primary/15",
    },
    {
      key: "active",
      label: "Active accounts",
      value: activeCount,
      hint:
        total > 0
          ? `${Math.round((activeCount / total) * 100)}% enabled`
          : "No accounts yet",
      icon: (
        <UserCheckIcon className="size-4 text-emerald-600 dark:text-emerald-400" />
      ),
      iconBg: "bg-emerald-500/10 ring-emerald-500/20",
    },
    {
      key: "pending",
      label: "Pending verification",
      value: pendingCount,
      hint:
        pendingCount === 0
          ? "All emails confirmed"
          : `${pendingCount} awaiting link`,
      icon: <ClockIcon className="size-4 text-amber-600 dark:text-amber-400" />,
      iconBg: "bg-amber-500/10 ring-amber-500/20",
    },
    {
      key: "privileged",
      label: "Admins & Creators",
      value: adminCount + creatorCount,
      hint: `${adminCount} admin · ${creatorCount} creator`,
      icon: <ShieldCheckIcon className="size-4 text-primary" />,
      iconBg: "bg-primary/10 ring-primary/15",
    },
  ]

  return (
    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
      {items.map((item) => {
        const isSelected = activeFilter === item.key

        return (
          <button
            key={item.key}
            type="button"
            disabled={isLoading}
            onClick={() =>
              onSelectFilter(
                isSelected && item.key !== "all" ? "all" : item.key,
              )
            }
            className="text-left focus-visible:outline-none"
          >
            <Card
              size="sm"
              className={cn(
                "h-full rounded-2xl border border-border/80 bg-card/90 shadow-sm ring-0 transition-all hover:border-border hover:bg-card",
                isSelected &&
                  item.key !== "all" &&
                  "border-primary/60 bg-card ring-2 ring-primary/25",
              )}
            >
              <CardContent className="flex items-start justify-between gap-3">
                <div className="space-y-1">
                  <p className="text-xs font-medium text-muted-foreground">
                    {item.label}
                  </p>
                  {isLoading ? (
                    <Skeleton className="h-7 w-12 rounded-lg" />
                  ) : (
                    <p className="font-heading text-2xl font-semibold tracking-tight tabular-nums text-foreground">
                      {item.value}
                    </p>
                  )}
                  <p className="text-xs text-muted-foreground">{item.hint}</p>
                </div>
                <span
                  className={cn(
                    "flex size-9 shrink-0 items-center justify-center rounded-xl ring-1",
                    item.iconBg,
                  )}
                >
                  {item.icon}
                </span>
              </CardContent>
            </Card>
          </button>
        )
      })}
    </div>
  )
}
