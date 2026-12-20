import { createTableHook, type RowData } from "@tanstack/react-table"
import { TableContent } from "./table-base"
import {
  TableBadgeCell,
  TableDateCell,
  TableSelectRow,
  TableTextCell,
  TableUserCell,
} from "./table-cells"
import { cellContext, headerContext, tableContext } from "./table-context"
import { appTableFeatures } from "./table-features"
import { TableSelectAll, TableSortHeader } from "./table-header"
import { TablePagination } from "./table-pagination"
import {
  TableFacetedFilter,
  TableSearch,
  TableToolbar,
  TableViewOptions,
} from "./table-toolbar"

/**
 * Shared empty fallback array so callers without loaded data keep a referentially stable array.
 */
export const EMPTY_TABLE_DATA: readonly never[] = []

/**
 * Application-wide TanStack Table v9 hook factory pre-bound to {@link appTableFeatures}
 * and reusable shadcn table, header, and cell components.
 */
export const {
  appFeatures,
  createAppColumnHelper,
  useAppTable,
  useTableContext: useTypedAppTableContext,
  useCellContext: useTypedAppCellContext,
  useHeaderContext: useTypedAppHeaderContext,
} = createTableHook({
  features: appTableFeatures,
  tableContext,
  cellContext,
  headerContext,
  tableComponents: {
    Toolbar: TableToolbar,
    Search: TableSearch,
    FacetedFilter: TableFacetedFilter,
    ViewOptions: TableViewOptions,
    Content: TableContent,
    Pagination: TablePagination,
  },
  headerComponents: {
    SortHeader: TableSortHeader,
    SelectAll: TableSelectAll,
  },
  cellComponents: {
    SelectRow: TableSelectRow,
    Text: TableTextCell,
    User: TableUserCell,
    Badge: TableBadgeCell,
    Date: TableDateCell,
  },
})

/**
 * Creates a standard row-selection column using {@link TableSelectAll} and {@link TableSelectRow}.
 */
export function createSelectionColumn<TData extends RowData>() {
  const helper = createAppColumnHelper<TData>()

  return helper.display({
    id: "select",
    header: ({ header }) => <header.SelectAll />,
    cell: ({ cell }) => <cell.SelectRow />,
    enableSorting: false,
    enableHiding: false,
    enableColumnFilter: false,
    enableGlobalFilter: false,
    meta: {
      label: "Select",
      headerClassName: "w-10",
      cellClassName: "w-10",
    },
  })
}
