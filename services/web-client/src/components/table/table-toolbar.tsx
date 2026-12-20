import type { ReactNode } from "react"
import {
  FilterIcon,
  RotateCcwIcon,
  SearchIcon,
  SlidersHorizontalIcon,
  XIcon,
} from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuGroup,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import {
  InputGroup,
  InputGroupAddon,
  InputGroupButton,
  InputGroupInput,
} from "@/components/ui/input-group"
import { cn } from "cn"
import { useTableContext } from "./table-context"

export interface TableToolbarProps {
  children?: ReactNode
  actions?: ReactNode
  showReset?: boolean
  resetLabel?: string
  onReset?: () => void
  className?: string
}

/**
 * Responsive toolbar layout for table search inputs, filters, and view actions.
 */
export function TableToolbar({
  children,
  actions,
  showReset = true,
  resetLabel = "Reset",
  onReset,
  className,
}: TableToolbarProps) {
  const table = useTableContext()

  return (
    <table.Subscribe
      selector={(state) => ({
        columnFilters: state.columnFilters,
        globalFilter: state.globalFilter,
      })}
    >
      {({ columnFilters, globalFilter }) => {
        const hasFilters =
          columnFilters.length > 0 ||
          (typeof globalFilter === "string"
            ? globalFilter.trim().length > 0
            : Boolean(globalFilter))

        const handleReset = () => {
          table.resetColumnFilters()
          table.setGlobalFilter("")
          table.setPageIndex(0)
          onReset?.()
        }

        return (
          <div
            className={cn(
              "flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between",
              className,
            )}
          >
            <div className="flex flex-1 flex-wrap items-center gap-2">
              {children}
              {showReset && hasFilters && (
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  onClick={handleReset}
                  className="h-9 px-2.5 text-muted-foreground"
                >
                  <RotateCcwIcon />
                  {resetLabel}
                </Button>
              )}
            </div>

            {actions && (
              <div className="flex shrink-0 flex-wrap items-center gap-2">
                {actions}
              </div>
            )}
          </div>
        )
      }}
    </table.Subscribe>
  )
}

export interface TableSearchProps {
  placeholder?: string
  /** Optional column ID to filter; defaults to global search across the table. */
  columnId?: string
  ariaLabel?: string
  className?: string
}

/**
 * Search input bound either to global table filtering or a specific column filter.
 */
export function TableSearch({
  placeholder = "Search...",
  columnId,
  ariaLabel = "Search table",
  className,
}: TableSearchProps) {
  const table = useTableContext()

  return (
    <table.Subscribe
      selector={(state) => ({
        globalFilter: state.globalFilter,
        columnFilters: state.columnFilters,
      })}
    >
      {({ globalFilter }) => {
        const column = columnId ? table.getColumn(columnId) : undefined
        const rawValue = column
          ? column.getFilterValue()
          : globalFilter
        const value = typeof rawValue === "string" ? rawValue : ""

        const updateValue = (next: string) => {
          if (column) {
            column.setFilterValue(next || undefined)
          } else {
            table.setGlobalFilter(next)
          }
          table.setPageIndex(0)
        }

        return (
          <InputGroup className={cn("w-full rounded-xl sm:max-w-xs", className)}>
            <InputGroupAddon align="inline-start">
              <SearchIcon />
            </InputGroupAddon>
            <InputGroupInput
              value={value}
              onChange={(event) => updateValue(event.target.value)}
              placeholder={placeholder}
              aria-label={ariaLabel}
            />
            {value.length > 0 && (
              <InputGroupAddon align="inline-end">
                <InputGroupButton
                  aria-label="Clear search"
                  size="icon-xs"
                  onClick={() => updateValue("")}
                >
                  <XIcon />
                </InputGroupButton>
              </InputGroupAddon>
            )}
          </InputGroup>
        )
      }}
    </table.Subscribe>
  )
}

export interface TableFacetedFilterOption {
  label: string
  value: string
  icon?: ReactNode
}

export interface TableFacetedFilterProps {
  columnId: string
  title: string
  options: readonly TableFacetedFilterOption[]
  multiSelect?: boolean
  showCounts?: boolean
  className?: string
}

/**
 * Faceted filter dropdown bound to a column's filter value (`arrIncludesSome` / array values).
 */
export function TableFacetedFilter({
  columnId,
  title,
  options,
  multiSelect = true,
  showCounts = true,
  className,
}: TableFacetedFilterProps) {
  const table = useTableContext()

  return (
    <table.Subscribe selector={(state) => state.columnFilters}>
      {() => {
        const column = table.getColumn(columnId)
        if (!column) {
          return null
        }

        const rawFilter = column.getFilterValue()
        const selectedValues = new Set<string>(
          Array.isArray(rawFilter)
            ? rawFilter.map(String)
            : typeof rawFilter === "string" && rawFilter
              ? [rawFilter]
              : [],
        )
        const facets = showCounts ? column.getFacetedUniqueValues() : undefined

        const setSelected = (nextValues: Set<string>) => {
          const array = Array.from(nextValues)
          column.setFilterValue(array.length > 0 ? array : undefined)
          table.setPageIndex(0)
        }

        const toggleValue = (optionValue: string, checked: boolean) => {
          const next = new Set(multiSelect ? selectedValues : [])
          if (checked) {
            next.add(optionValue)
          } else {
            next.delete(optionValue)
          }
          setSelected(next)
        }

        return (
          <DropdownMenu>
            <DropdownMenuTrigger
              render={
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className={cn(
                    "h-9 rounded-xl border-dashed bg-card/80 px-3 font-medium",
                    selectedValues.size > 0 && "border-primary/40",
                    className,
                  )}
                />
              }
            >
              <FilterIcon className="text-muted-foreground" />
              <span>{title}</span>
              {selectedValues.size > 0 && (
                <>
                  <span className="h-3.5 w-px bg-border" />
                  <div className="flex items-center gap-1">
                    {selectedValues.size > 2 ? (
                      <Badge variant="secondary" className="px-1.5 font-normal">
                        {selectedValues.size} selected
                      </Badge>
                    ) : (
                      options
                        .filter((opt) => selectedValues.has(opt.value))
                        .map((opt) => (
                          <Badge
                            key={opt.value}
                            variant="secondary"
                            className="px-1.5 font-normal"
                          >
                            {opt.label}
                          </Badge>
                        ))
                    )}
                  </div>
                </>
              )}
            </DropdownMenuTrigger>

            <DropdownMenuContent align="start" className="min-w-52">
              <DropdownMenuGroup>
                <DropdownMenuLabel>{title}</DropdownMenuLabel>
                <DropdownMenuSeparator />
                {options.map((option) => {
                  const isChecked = selectedValues.has(option.value)
                  const count = facets?.get(option.value)

                  return (
                    <DropdownMenuCheckboxItem
                      key={option.value}
                      checked={isChecked}
                      onCheckedChange={(checked) =>
                        toggleValue(option.value, checked)
                      }
                    >
                      {option.icon}
                      <span className="flex-1 truncate">{option.label}</span>
                      {count !== undefined && (
                        <span className="ml-2 font-mono text-xs text-muted-foreground">
                          {count}
                        </span>
                      )}
                    </DropdownMenuCheckboxItem>
                  )
                })}
              </DropdownMenuGroup>
              {selectedValues.size > 0 && (
                <>
                  <DropdownMenuSeparator />
                  <DropdownMenuItem
                    className="justify-center text-center"
                    onClick={() => setSelected(new Set())}
                  >
                    Clear {title.toLowerCase()}
                  </DropdownMenuItem>
                </>
              )}
            </DropdownMenuContent>
          </DropdownMenu>
        )
      }}
    </table.Subscribe>
  )
}

export interface TableViewOptionsProps {
  label?: string
  className?: string
}

/**
 * Dropdown menu to toggle visibility of hideable columns.
 */
export function TableViewOptions({
  label = "Columns",
  className,
}: TableViewOptionsProps) {
  const table = useTableContext()

  return (
    <table.Subscribe selector={(state) => state.columnVisibility}>
      {() => {
        const hideableColumns = table
          .getAllLeafColumns()
          .filter(
            (column) =>
              typeof column.accessorFn !== "undefined" && column.getCanHide(),
          )

        if (hideableColumns.length === 0) {
          return null
        }

        return (
          <DropdownMenu>
            <DropdownMenuTrigger
              render={
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className={cn("h-9 rounded-xl bg-card/80 px-3", className)}
                />
              }
            >
              <SlidersHorizontalIcon className="text-muted-foreground" />
              <span>{label}</span>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="min-w-44">
              <DropdownMenuGroup>
                <DropdownMenuLabel>Toggle columns</DropdownMenuLabel>
                <DropdownMenuSeparator />
                {hideableColumns.map((column) => {
                  const displayName = column.columnDef.meta?.label ?? column.id

                  return (
                    <DropdownMenuCheckboxItem
                      key={column.id}
                      checked={column.getIsVisible()}
                      onCheckedChange={(checked) =>
                        column.toggleVisibility(checked)
                      }
                      className="capitalize"
                    >
                      {displayName}
                    </DropdownMenuCheckboxItem>
                  )
                })}
              </DropdownMenuGroup>
            </DropdownMenuContent>
          </DropdownMenu>
        )
      }}
    </table.Subscribe>
  )
}
