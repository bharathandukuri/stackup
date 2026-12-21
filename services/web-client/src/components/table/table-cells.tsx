import type { ReactNode } from "react"
import type { VariantProps } from "class-variance-authority"
import { format, formatDistanceToNow } from "date-fns"
import { Badge, type badgeVariants } from "@/components/ui/badge"
import { Checkbox } from "@/components/ui/checkbox"
import { cn } from "cn"
import { useCellContext, useTableContext } from "./table-context"

type BadgeVariant = VariantProps<typeof badgeVariants>["variant"]

function useOptionalCellContext() {
  try {
    return useCellContext()
  } catch {
    return null
  }
}

/**
 * Row selection checkbox item integrated with TanStack Table row selection.
 */
export function TableSelectRow({ className }: { className?: string }) {
  const table = useTableContext()
  const cell = useCellContext()

  return (
    <table.Subscribe selector={(state) => state.rowSelection}>
      {() => (
        <div onClick={(event) => event.stopPropagation()}>
          <Checkbox
            checked={cell.row.getIsSelected()}
            disabled={!cell.row.getCanSelect()}
            onCheckedChange={(checked) => cell.row.toggleSelected(checked)}
            aria-label="Select row"
            className={cn("translate-y-[1px]", className)}
          />
        </div>
      )}
    </table.Subscribe>
  )
}

export interface TableTextCellProps {
  value?: ReactNode
  fallback?: string
  muted?: boolean
  mono?: boolean
  truncate?: boolean
  className?: string
}

/**
 * Standardized text cell with fallback formatting, optional truncation, and monospace support.
 */
export function TableTextCell({
  value,
  fallback = "—",
  muted = false,
  mono = false,
  truncate = true,
  className,
}: TableTextCellProps) {
  const cell = useOptionalCellContext()
  const resolved = value !== undefined ? value : (cell?.getValue() as ReactNode)
  const isEmpty =
    resolved === null || resolved === undefined || resolved === ""

  return (
    <span
      className={cn(
        "block text-sm",
        truncate && "max-w-[260px] truncate",
        muted && "text-muted-foreground",
        mono && "font-mono text-xs",
        isEmpty && "text-muted-foreground/70",
        className,
      )}
    >
      {isEmpty ? fallback : resolved}
    </span>
  )
}

export interface TableUserCellProps {
  name: string
  subtitle?: string
  badge?: string
  className?: string
}

function getInitials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean)
  if (parts.length === 0) {
    return "?"
  }
  if (parts.length === 1) {
    return parts[0].slice(0, 2).toUpperCase()
  }
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase()
}

/**
 * Identity cell pairing initials avatar, primary name, optional tag, and secondary text.
 */
export function TableUserCell({
  name,
  subtitle,
  badge,
  className,
}: TableUserCellProps) {
  return (
    <div className={cn("flex min-w-0 items-center gap-3", className)}>
      <span
        aria-hidden="true"
        className="flex size-8 shrink-0 items-center justify-center rounded-full bg-primary/10 text-xs font-semibold text-primary ring-1 ring-primary/15"
      >
        {getInitials(name)}
      </span>
      <div className="min-w-0 space-y-0.5">
        <div className="flex items-center gap-1.5">
          <span className="truncate text-sm font-medium text-foreground">
            {name}
          </span>
          {badge && (
            <Badge variant="secondary" className="h-4 px-1.5 text-[10px]">
              {badge}
            </Badge>
          )}
        </div>
        {subtitle && (
          <p className="truncate text-xs text-muted-foreground">{subtitle}</p>
        )}
      </div>
    </div>
  )
}

export interface TableBadgeOption {
  label?: string
  variant?: BadgeVariant
  icon?: ReactNode
  className?: string
}

export interface TableBadgeCellProps {
  value?: string | number | boolean | null
  variants: Record<string, TableBadgeOption>
  fallbackLabel?: string
  fallbackVariant?: BadgeVariant
  className?: string
}

/**
 * Maps discrete cell values to shadcn {@link Badge} styles uniformly via a lookup map.
 */
export function TableBadgeCell({
  value,
  variants,
  fallbackLabel = "Unknown",
  fallbackVariant = "outline",
  className,
}: TableBadgeCellProps) {
  const cell = useOptionalCellContext()
  const raw = value !== undefined ? value : cell?.getValue()
  const key = raw === null || raw === undefined ? "" : String(raw)
  const config = variants[key]

  return (
    <Badge
      variant={config?.variant ?? fallbackVariant}
      className={cn(config?.className, className)}
    >
      {config?.icon}
      {config?.label ?? (key || fallbackLabel)}
    </Badge>
  )
}

export interface TableDateCellProps {
  value?: Date | string | number | null
  preset?: "short" | "dateTime" | "relative"
  fallback?: string
  className?: string
}

/**
 * Formats ISO dates, timestamps, or Date instances with an exact tooltip on hover.
 */
export function TableDateCell({
  value,
  preset = "short",
  fallback = "—",
  className,
}: TableDateCellProps) {
  const cell = useOptionalCellContext()
  const raw = value !== undefined ? value : cell?.getValue()

  if (raw === null || raw === undefined || raw === "") {
    return (
      <span className={cn("text-sm text-muted-foreground/70", className)}>
        {fallback}
      </span>
    )
  }

  const parsed = raw instanceof Date ? raw : new Date(String(raw))
  if (Number.isNaN(parsed.getTime())) {
    return (
      <span className={cn("text-sm text-muted-foreground", className)}>
        {String(raw)}
      </span>
    )
  }

  const fullTimestamp = format(parsed, "PPpp")
  const display =
    preset === "relative"
      ? formatDistanceToNow(parsed, { addSuffix: true })
      : preset === "dateTime"
        ? format(parsed, "MMM d, yyyy HH:mm")
        : format(parsed, "MMM d, yyyy")

  return (
    <time
      dateTime={parsed.toISOString()}
      title={fullTimestamp}
      className={cn("text-sm text-muted-foreground", className)}
    >
      {display}
    </time>
  )
}
