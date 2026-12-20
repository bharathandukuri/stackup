import type { Column, RowData } from "@tanstack/react-table"
import {
  ArrowDownIcon,
  ArrowUpIcon,
  ChevronsUpDownIcon,
  EyeOffIcon,
  XIcon,
} from "lucide-react"
import { Button } from "@/components/ui/button"
import { Checkbox } from "@/components/ui/checkbox"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import { cn } from "cn"
import { useHeaderContext, useTableContext } from "./table-context"
import type { AppTableFeatures, TableColumnAlign } from "./table-features"

const ALIGN_CLASS_MAP: Record<TableColumnAlign, string> = {
  left: "justify-start text-left",
  center: "justify-center text-center",
  right: "justify-end text-right",
}

export interface TableSortHeaderProps<TData extends RowData = RowData> {
  title: string
  /** Optional column override when rendered outside `<table.AppHeader>`. */
  column?: Column<AppTableFeatures, TData, unknown>
  variant?: "toggle" | "menu"
  align?: TableColumnAlign
  className?: string
}

function SortStateIcon({
  direction,
}: {
  direction: false | "asc" | "desc"
}) {
  if (direction === "asc") {
    return <ArrowUpIcon className="text-primary" />
  }
  if (direction === "desc") {
    return <ArrowDownIcon className="text-primary" />
  }
  return <ChevronsUpDownIcon className="text-muted-foreground/70" />
}

/**
 * Reusable sortable column header integrated with TanStack Table sorting and visibility.
 */
export function TableSortHeader<TData extends RowData = RowData>({
  title,
  column: columnProp,
  variant = "toggle",
  align,
  className,
}: TableSortHeaderProps<TData>) {
  const headerFromContext = useOptionalHeaderContext()
  const column = (columnProp ?? headerFromContext?.column) as
    | Column<AppTableFeatures, TData, unknown>
    | undefined

  if (!column) {
    return <span className={className}>{title}</span>
  }

  const resolvedAlign = align ?? column.columnDef.meta?.align ?? "left"
  const alignClass = ALIGN_CLASS_MAP[resolvedAlign]

  if (!column.getCanSort()) {
    return (
      <div className={cn("flex items-center", alignClass, className)}>
        <span>{title}</span>
      </div>
    )
  }

  const sorted = column.getIsSorted()

  if (variant === "toggle") {
    return (
      <div className={cn("flex items-center", alignClass)}>
        <Button
          type="button"
          variant="ghost"
          size="sm"
          onClick={column.getToggleSortingHandler()}
          className={cn(
            "-ml-2.5 h-8 gap-1.5 px-2.5 font-medium text-foreground hover:bg-muted/70",
            resolvedAlign === "right" && "-mr-2.5 ml-0",
            className,
          )}
        >
          <span>{title}</span>
          <SortStateIcon direction={sorted} />
        </Button>
      </div>
    )
  }

  return (
    <div className={cn("flex items-center", alignClass)}>
      <DropdownMenu>
        <DropdownMenuTrigger
          render={
            <Button
              type="button"
              variant="ghost"
              size="sm"
              className={cn(
                "-ml-2.5 h-8 gap-1.5 px-2.5 font-medium text-foreground hover:bg-muted/70 data-[popup-open]:bg-muted/70",
                resolvedAlign === "right" && "-mr-2.5 ml-0",
                className,
              )}
            />
          }
        >
          <span>{title}</span>
          <SortStateIcon direction={sorted} />
        </DropdownMenuTrigger>
        <DropdownMenuContent align={resolvedAlign === "right" ? "end" : "start"}>
          <DropdownMenuItem onClick={() => column.toggleSorting(false)}>
            <ArrowUpIcon />
            Sort ascending
          </DropdownMenuItem>
          <DropdownMenuItem onClick={() => column.toggleSorting(true)}>
            <ArrowDownIcon />
            Sort descending
          </DropdownMenuItem>
          {sorted && (
            <DropdownMenuItem onClick={() => column.clearSorting()}>
              <XIcon />
              Clear sort
            </DropdownMenuItem>
          )}
          {column.getCanHide() && (
            <>
              <DropdownMenuSeparator />
              <DropdownMenuItem onClick={() => column.toggleVisibility(false)}>
                <EyeOffIcon />
                Hide column
              </DropdownMenuItem>
            </>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
    </div>
  )
}

function useOptionalHeaderContext() {
  try {
    return useHeaderContext()
  } catch {
    return null
  }
}

/**
 * Header checkbox for toggling selection across all visible rows on the current page.
 */
export function TableSelectAll({ className }: { className?: string }) {
  const table = useTableContext()

  return (
    <table.Subscribe selector={(state) => state.rowSelection}>
      {() => (
        <Checkbox
          checked={table.getIsAllPageRowsSelected()}
          indeterminate={
            !table.getIsAllPageRowsSelected() &&
            table.getIsSomePageRowsSelected()
          }
          onCheckedChange={(checked) => table.toggleAllPageRowsSelected(checked)}
          aria-label="Select all rows on current page"
          className={cn("translate-y-[1px]", className)}
        />
      )}
    </table.Subscribe>
  )
}
