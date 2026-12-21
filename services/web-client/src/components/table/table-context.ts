import { createContext, useContext } from "react"
import { createTableHookContexts } from "@tanstack/react-table"
import type { AppTableFeatures } from "./table-features"

export const {
  tableContext,
  cellContext,
  headerContext,
  useTableContext,
  useCellContext,
  useHeaderContext,
} = createTableHookContexts<AppTableFeatures>()

export interface TableStatusContextValue {
  isLoading: boolean
  isFetching: boolean
  error: string | null
  onRetry?: () => void
}

const DEFAULT_TABLE_STATUS: TableStatusContextValue = {
  isLoading: false,
  isFetching: false,
  error: null,
}

export const TableStatusContext =
  createContext<TableStatusContextValue>(DEFAULT_TABLE_STATUS)

/**
 * Reads optional loading, fetching, and error status provided by {@link TableBase}.
 */
export function useTableStatus(): TableStatusContextValue {
  return useContext(TableStatusContext)
}
