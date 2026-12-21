import type { ReactNode } from "react"
import { MoreHorizontalIcon } from "lucide-react"
import { Button } from "@/components/ui/button"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuSub,
  DropdownMenuSubContent,
  DropdownMenuSubTrigger,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import { cn } from "cn"

export interface TableRowActionsProps {
  children: ReactNode
  label?: string
  align?: "start" | "center" | "end"
  disabled?: boolean
  className?: string
}

/**
 * Reusable overflow action menu trigger for table rows.
 */
export function TableRowActions({
  children,
  label = "Open row actions",
  align = "end",
  disabled = false,
  className,
}: TableRowActionsProps) {
  return (
    <div
      className="inline-flex justify-end"
      onClick={(event) => event.stopPropagation()}
    >
      <DropdownMenu>
        <DropdownMenuTrigger
          disabled={disabled}
          render={
            <Button
              type="button"
              variant="ghost"
              size="icon-sm"
              aria-label={label}
              className={cn("data-[popup-open]:bg-muted", className)}
            />
          }
        >
          <MoreHorizontalIcon />
        </DropdownMenuTrigger>
        <DropdownMenuContent align={align}>{children}</DropdownMenuContent>
      </DropdownMenu>
    </div>
  )
}

export const TableRowActionGroup = DropdownMenuGroup
export const TableRowActionItem = DropdownMenuItem
export const TableRowActionLabel = DropdownMenuLabel
export const TableRowActionSeparator = DropdownMenuSeparator
export const TableRowActionSub = DropdownMenuSub
export const TableRowActionSubTrigger = DropdownMenuSubTrigger
export const TableRowActionSubContent = DropdownMenuSubContent
