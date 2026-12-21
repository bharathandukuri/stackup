import {
  ChevronLeftIcon,
  ChevronRightIcon,
  ChevronsLeftIcon,
  ChevronsRightIcon,
} from "lucide-react"
import { Button } from "@/components/ui/button"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { cn } from "cn"
import { useTableContext } from "./table-context"

const DEFAULT_PAGE_SIZE_OPTIONS = [10, 20, 30, 50] as const

export interface TablePaginationProps {
  pageSizeOptions?: readonly number[]
  showPageSize?: boolean
  showSummary?: boolean
  className?: string
}

/**
 * Pagination bar with row summary, page-size selector, and navigation controls.
 */
export function TablePagination({
  pageSizeOptions = DEFAULT_PAGE_SIZE_OPTIONS,
  showPageSize = true,
  showSummary = true,
  className,
}: TablePaginationProps) {
  const table = useTableContext()

  return (
    <table.Subscribe
      selector={(state) => ({
        pagination: state.pagination,
        rowSelection: state.rowSelection,
        columnFilters: state.columnFilters,
        globalFilter: state.globalFilter,
      })}
    >
      {({ pagination, rowSelection }) => {
        const totalRows = table.getRowCount()
        const selectedCount = Object.values(rowSelection).filter(Boolean).length
        const pageCount = Math.max(table.getPageCount(), 1)
        const pageIndex = Math.min(pagination.pageIndex, pageCount - 1)
        const pageSize = pagination.pageSize
        const currentRowsCount = table.getRowModel().rows.length
        const rangeStart =
          totalRows === 0 || currentRowsCount === 0
            ? 0
            : pageIndex * pageSize + 1
        const rangeEnd =
          totalRows === 0 || currentRowsCount === 0
            ? 0
            : Math.min(rangeStart + currentRowsCount - 1, totalRows)

        return (
          <div
            className={cn(
              "flex flex-col gap-3 px-1 sm:flex-row sm:items-center sm:justify-between",
              className,
            )}
          >
            {showSummary ? (
              <p className="text-xs text-muted-foreground">
                {selectedCount > 0 ? (
                  <>
                    <span className="font-medium text-foreground">
                      {selectedCount}
                    </span>{" "}
                    of{" "}
                    <span className="font-medium text-foreground">
                      {totalRows}
                    </span>{" "}
                    row(s) selected
                  </>
                ) : totalRows === 0 ? (
                  "0 results"
                ) : currentRowsCount === 0 ? (
                  <>
                    <span className="font-medium text-foreground">
                      {totalRows}
                    </span>{" "}
                    total
                  </>
                ) : (
                  <>
                    Showing{" "}
                    <span className="font-medium text-foreground">
                      {rangeStart}–{rangeEnd}
                    </span>{" "}
                    of{" "}
                    <span className="font-medium text-foreground">
                      {totalRows}
                    </span>
                  </>
                )}
              </p>
            ) : (
              <div />
            )}

            <div className="flex flex-wrap items-center justify-between gap-4 sm:justify-end">
              {showPageSize && (
                <div className="flex items-center gap-2">
                  <span className="text-xs text-muted-foreground">Rows</span>
                  <Select
                    value={String(pageSize)}
                    onValueChange={(value) => {
                      if (value !== null) {
                        table.setPageSize(Number(value))
                        table.setPageIndex(0)
                      }
                    }}
                  >
                    <SelectTrigger size="sm" className="h-8 w-[4.5rem] rounded-xl">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent align="end">
                      {pageSizeOptions.map((size) => (
                        <SelectItem key={size} value={String(size)}>
                          {size}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
              )}

              <div className="flex items-center gap-1.5">
                <span className="mr-1 text-xs text-muted-foreground">
                  Page{" "}
                  <span className="font-medium text-foreground">
                    {pageIndex + 1}
                  </span>{" "}
                  of{" "}
                  <span className="font-medium text-foreground">
                    {pageCount}
                  </span>
                </span>

                <Button
                  type="button"
                  variant="outline"
                  size="icon-sm"
                  className="rounded-xl"
                  aria-label="First page"
                  disabled={!table.getCanPreviousPage()}
                  onClick={() => table.firstPage()}
                >
                  <ChevronsLeftIcon />
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="icon-sm"
                  className="rounded-xl"
                  aria-label="Previous page"
                  disabled={!table.getCanPreviousPage()}
                  onClick={() => table.previousPage()}
                >
                  <ChevronLeftIcon />
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="icon-sm"
                  className="rounded-xl"
                  aria-label="Next page"
                  disabled={!table.getCanNextPage()}
                  onClick={() => table.nextPage()}
                >
                  <ChevronRightIcon />
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="icon-sm"
                  className="rounded-xl"
                  aria-label="Last page"
                  disabled={!table.getCanNextPage()}
                  onClick={() => table.lastPage()}
                >
                  <ChevronsRightIcon />
                </Button>
              </div>
            </div>
          </div>
        )
      }}
    </table.Subscribe>
  )
}
