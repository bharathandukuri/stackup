import { useMemo, type ReactNode } from "react"
import type {
  AppCellComponent,
  AppHeaderComponent,
  Cell,
  Header,
  Row,
  RowData,
} from "@tanstack/react-table"
import { AlertCircleIcon, InboxIcon, RefreshCwIcon, RotateCcwIcon } from "lucide-react"
import { Button } from "@/components/ui/button"
import {
  Empty,
  EmptyContent,
  EmptyDescription,
  EmptyHeader,
  EmptyMedia,
  EmptyTitle,
} from "@/components/ui/empty"
import { Skeleton } from "@/components/ui/skeleton"
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table"
import { cn } from "cn"
import {
  TableStatusContext,
  useTableContext,
  useTableStatus,
} from "./table-context"
import type { AppTableFeatures, TableColumnAlign } from "./table-features"

const CELL_ALIGN_CLASS_MAP: Record<TableColumnAlign, string> = {
  left: "text-left",
  center: "text-center",
  right: "text-right",
}

interface AppTableWrapperMethods<TData extends RowData> {
  AppHeader?: AppHeaderComponent<AppTableFeatures, TData, Record<string, never>>
  AppCell?: AppCellComponent<AppTableFeatures, TData, Record<string, never>>
}

export interface TableBaseProps {
  children: ReactNode
  title?: ReactNode
  description?: ReactNode
  actions?: ReactNode
  isLoading?: boolean
  isFetching?: boolean
  error?: string | null
  onRetry?: () => void
  className?: string
}

/**
 * Shared layout container and async status provider for tables (analogous to {@link FormBase}).
 */
export function TableBase({
  children,
  title,
  description,
  actions,
  isLoading = false,
  isFetching = false,
  error = null,
  onRetry,
  className,
}: TableBaseProps) {
  const statusValue = useMemo(
    () => ({ isLoading, isFetching, error, onRetry }),
    [isLoading, isFetching, error, onRetry],
  )

  return (
    <TableStatusContext.Provider value={statusValue}>
      <div data-slot="data-table" className={cn("space-y-4", className)}>
        {(title || description || actions) && (
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
            <div className="space-y-1">
              {title && (
                <h2 className="font-heading text-lg font-medium tracking-tight text-foreground">
                  {title}
                </h2>
              )}
              {description && (
                <p className="text-sm text-muted-foreground">{description}</p>
              )}
            </div>
            {actions && (
              <div className="flex shrink-0 flex-wrap items-center gap-2">
                {actions}
              </div>
            )}
          </div>
        )}
        {children}
      </div>
    </TableStatusContext.Provider>
  )
}

export interface TableContentProps<TData extends RowData = RowData> {
  density?: "default" | "compact"
  stickyHeader?: boolean
  loadingRowCount?: number
  emptyIcon?: ReactNode
  emptyTitle?: string
  emptyDescription?: string
  emptyAction?: ReactNode
  onRowClick?: (row: Row<AppTableFeatures, TData>) => void
  getRowClassName?: (row: Row<AppTableFeatures, TData>) => string | undefined
  className?: string
  tableClassName?: string
}

/**
 * Renders the styled shadcn {@link Table} bound to the enclosing {@link TableBase} and AppTable.
 */
export function TableContent<TData extends RowData = RowData>({
  density = "default",
  stickyHeader = false,
  loadingRowCount = 5,
  emptyIcon,
  emptyTitle = "No results found",
  emptyDescription = "Try adjusting your search or filter criteria.",
  emptyAction,
  onRowClick,
  getRowClassName,
  className,
  tableClassName,
}: TableContentProps<TData>) {
  const table = useTableContext<TData>()
  const { isLoading, isFetching, error, onRetry } = useTableStatus()
  const { AppHeader, AppCell } = table as unknown as AppTableWrapperMethods<TData>
  const isCompact = density === "compact"

  return (
    <table.Subscribe
      selector={(state) => ({
        sorting: state.sorting,
        columnFilters: state.columnFilters,
        globalFilter: state.globalFilter,
        columnVisibility: state.columnVisibility,
        pagination: state.pagination,
        rowSelection: state.rowSelection,
      })}
    >
      {({ columnFilters, globalFilter }) => {
        const headerGroups = table.getHeaderGroups()
        const rows = table.getRowModel().rows
        const visibleColumnCount = Math.max(
          table.getVisibleLeafColumns().length,
          1,
        )
        const hasFilters =
          columnFilters.length > 0 ||
          (typeof globalFilter === "string"
            ? globalFilter.trim().length > 0
            : Boolean(globalFilter))

        const renderHeaderCell = (
          header: Header<AppTableFeatures, TData, unknown>,
        ) => {
          const meta = header.column.columnDef.meta
          const alignClass =
            CELL_ALIGN_CLASS_MAP[meta?.align ?? "left"]

          const content = AppHeader ? (
            <AppHeader header={header}>
              {(extendedHeader) =>
                header.isPlaceholder ? null : <extendedHeader.FlexRender />
              }
            </AppHeader>
          ) : header.isPlaceholder ? null : (
            <table.FlexRender header={header} />
          )

          return (
            <TableHead
              key={header.id}
              colSpan={header.colSpan}
              className={cn(
                "text-xs font-medium text-muted-foreground",
                isCompact && "h-10 px-3",
                alignClass,
                meta?.headerClassName,
              )}
            >
              {content}
            </TableHead>
          )
        }

        const renderBodyCell = (cell: Cell<AppTableFeatures, TData, unknown>) => {
          const meta = cell.column.columnDef.meta
          const alignClass = CELL_ALIGN_CLASS_MAP[meta?.align ?? "left"]

          const content = AppCell ? (
            <AppCell cell={cell}>
              {(extendedCell) => <extendedCell.FlexRender />}
            </AppCell>
          ) : (
            <table.FlexRender cell={cell} />
          )

          return (
            <TableCell
              key={cell.id}
              className={cn(
                isCompact && "px-3 py-2",
                alignClass,
                meta?.cellClassName,
              )}
            >
              {content}
            </TableCell>
          )
        }

        return (
          <div
            className={cn(
              "relative overflow-hidden rounded-2xl border border-border/80 bg-card/95 shadow-sm backdrop-blur-sm",
              className,
            )}
          >
            {isFetching && !isLoading && (
              <div
                aria-hidden="true"
                className="pointer-events-none absolute inset-x-0 top-0 z-10 h-0.5 animate-pulse bg-primary/70"
              />
            )}

            <Table className={tableClassName}>
              <TableHeader
                className={cn(
                  "bg-muted/35",
                  stickyHeader && "sticky top-0 z-10 backdrop-blur-sm",
                )}
              >
                {headerGroups.map((headerGroup) => (
                  <TableRow
                    key={headerGroup.id}
                    className="hover:bg-transparent"
                  >
                    {headerGroup.headers.map(renderHeaderCell)}
                  </TableRow>
                ))}
              </TableHeader>

              <TableBody>
                {isLoading ? (
                  Array.from({ length: loadingRowCount }).map((_, rowIdx) => (
                    <TableRow key={`skeleton-${rowIdx}`} className="hover:bg-transparent">
                      {Array.from({ length: visibleColumnCount }).map(
                        (__, colIdx) => (
                          <TableCell
                            key={`skeleton-${rowIdx}-${colIdx}`}
                            className={cn(isCompact && "px-3 py-2.5")}
                          >
                            <Skeleton className="h-5 w-full max-w-[180px]" />
                          </TableCell>
                        ),
                      )}
                    </TableRow>
                  ))
                ) : error ? (
                  <TableRow className="hover:bg-transparent">
                    <TableCell colSpan={visibleColumnCount} className="p-0">
                      <Empty className="border-0 py-10">
                        <EmptyHeader>
                          <EmptyMedia
                            variant="icon"
                            className="bg-destructive/10 text-destructive"
                          >
                            <AlertCircleIcon />
                          </EmptyMedia>
                          <EmptyTitle className="text-base">
                            Unable to load data
                          </EmptyTitle>
                          <EmptyDescription>{error}</EmptyDescription>
                        </EmptyHeader>
                        {onRetry && (
                          <EmptyContent>
                            <Button
                              type="button"
                              variant="outline"
                              size="sm"
                              onClick={onRetry}
                            >
                              <RefreshCwIcon />
                              Try again
                            </Button>
                          </EmptyContent>
                        )}
                      </Empty>
                    </TableCell>
                  </TableRow>
                ) : rows.length === 0 ? (
                  <TableRow className="hover:bg-transparent">
                    <TableCell colSpan={visibleColumnCount} className="p-0">
                      <Empty className="border-0 py-10">
                        <EmptyHeader>
                          <EmptyMedia variant="icon">
                            {emptyIcon ?? <InboxIcon />}
                          </EmptyMedia>
                          <EmptyTitle className="text-base">
                            {emptyTitle}
                          </EmptyTitle>
                          <EmptyDescription>
                            {hasFilters
                              ? emptyDescription
                              : "There are no items to display yet."}
                          </EmptyDescription>
                        </EmptyHeader>
                        {(emptyAction || hasFilters) && (
                          <EmptyContent className="flex-row justify-center gap-2">
                            {hasFilters && (
                              <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                onClick={() => {
                                  table.resetColumnFilters()
                                  table.setGlobalFilter("")
                                  table.setPageIndex(0)
                                }}
                              >
                                <RotateCcwIcon />
                                Clear filters
                              </Button>
                            )}
                            {emptyAction}
                          </EmptyContent>
                        )}
                      </Empty>
                    </TableCell>
                  </TableRow>
                ) : (
                  rows.map((row) => (
                    <TableRow
                      key={row.id}
                      data-state={row.getIsSelected() ? "selected" : undefined}
                      onClick={onRowClick ? () => onRowClick(row) : undefined}
                      className={cn(
                        onRowClick && "cursor-pointer",
                        getRowClassName?.(row),
                      )}
                    >
                      {row.getVisibleCells().map(renderBodyCell)}
                    </TableRow>
                  ))
                )}
              </TableBody>
            </Table>
          </div>
        )
      }}
    </table.Subscribe>
  )
}
