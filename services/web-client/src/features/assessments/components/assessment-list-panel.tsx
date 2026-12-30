import { useCallback, useEffect, useMemo, useState } from "react"
import type {
  ColumnFiltersState,
  PaginationState,
  SortingState,
  Updater,
} from "@tanstack/react-table"
import {
  ArchiveIcon,
  CalendarClockIcon,
  CheckCircle2Icon,
  ClipboardListIcon,
  ClockIcon,
  EyeIcon,
  FileEditIcon,
  PencilIcon,
  RadioIcon,
  RotateCcwIcon,
  Trash2Icon,
} from "lucide-react"
import {
  EMPTY_TABLE_DATA,
  TableBase,
  TableRowActionItem,
  TableRowActionSeparator,
  TableRowActions,
  createAppColumnHelper,
  useAppTable,
  type TableBadgeOption,
  type TableFacetedFilterOption,
} from "@/components/table"
import {
  AssessmentActionDialog,
  type PendingAssessmentAction,
} from "@/features/assessments/components/assessment-action-dialog"
import {
  useArchiveAssessmentMutation,
  useAssessmentsQuery,
  useDeleteAssessmentMutation,
  useUnpublishAssessmentMutation,
} from "@/features/assessments/hooks/use-assessments-queries"
import type {
  AssessmentSortField,
  AssessmentSummary,
} from "@/features/assessments/types/assessment"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import {
  ALLOWED_ASSESSMENT_SORT_FIELDS,
  DEFAULT_ASSESSMENT_PAGE_SIZE,
  type AssessmentsSearchParams,
} from "@/features/assessments/utils/assessment-search"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const STATUS_BADGE_VARIANTS: Record<string, TableBadgeOption> = {
  DRAFT: {
    label: "Draft",
    variant: "outline",
    icon: <FileEditIcon />,
  },
  PUBLISHED: {
    label: "Published",
    variant: "default",
    icon: <CheckCircle2Icon />,
  },
  ARCHIVED: {
    label: "Archived",
    variant: "secondary",
    icon: <ArchiveIcon />,
  },
}

const WINDOW_BADGE_VARIANTS: Record<string, TableBadgeOption> = {
  UNSCHEDULED: {
    label: "Unscheduled",
    variant: "outline",
    icon: <CalendarClockIcon />,
  },
  UPCOMING: {
    label: "Upcoming",
    variant: "secondary",
    icon: <ClockIcon />,
  },
  LIVE: {
    label: "Live",
    variant: "default",
    icon: <RadioIcon />,
  },
  ENDED: {
    label: "Ended",
    variant: "outline",
  },
}

const STATUS_FILTER_OPTIONS: readonly TableFacetedFilterOption[] = [
  { label: "Draft", value: "DRAFT" },
  { label: "Published", value: "PUBLISHED" },
  { label: "Archived", value: "ARCHIVED" },
]

const WINDOW_FILTER_OPTIONS: readonly TableFacetedFilterOption[] = [
  { label: "Unscheduled", value: "UNSCHEDULED" },
  { label: "Upcoming", value: "UPCOMING" },
  { label: "Live", value: "LIVE" },
  { label: "Ended", value: "ENDED" },
]

const assessmentColumnHelper = createAppColumnHelper<AssessmentSummary>()

function buildColumnFilters(
  searchParams: AssessmentsSearchParams,
): ColumnFiltersState {
  const filters: ColumnFiltersState = []
  if (searchParams.status) {
    filters.push({ id: "status", value: [searchParams.status] })
  }
  if (searchParams.windowState) {
    filters.push({ id: "windowState", value: [searchParams.windowState] })
  }
  return filters
}

function extractFirstFilterValue(
  filters: ColumnFiltersState,
  columnId: string,
): string | undefined {
  const entry = filters.find((item) => item.id === columnId)
  if (!entry || !Array.isArray(entry.value) || entry.value.length === 0) {
    return undefined
  }
  return typeof entry.value[0] === "string" ? entry.value[0] : undefined
}

export interface AssessmentListPanelProps {
  searchParams: AssessmentsSearchParams
  onSearchPatch: (
    patch: Partial<AssessmentsSearchParams>,
    replace?: boolean,
  ) => void
  onOpenAssessment?: (assessmentId: string) => void
  onTotalElementsChange?: (totalElements: number | undefined) => void
}

export function AssessmentListPanel({
  searchParams,
  onSearchPatch,
  onOpenAssessment,
  onTotalElementsChange,
}: AssessmentListPanelProps) {
  const [searchDraft, setSearchDraft] = useState<string | null>(null)
  const [pendingAction, setPendingAction] =
    useState<PendingAssessmentAction | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)

  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])

  useEffect(() => {
    if (searchDraft === null) {
      return
    }
    const trimmed = searchDraft.trim()
    if (trimmed === (searchParams.q ?? "")) {
      const clearTimer = window.setTimeout(() => setSearchDraft(null), 0)
      return () => window.clearTimeout(clearTimer)
    }

    const timerId = window.setTimeout(() => {
      setSearchDraft(null)
      onSearchPatch({
        q: trimmed.length > 0 ? trimmed : undefined,
        page: undefined,
      })
    }, 300)
    return () => window.clearTimeout(timerId)
  }, [searchDraft, searchParams.q, onSearchPatch])

  const pagination: PaginationState = useMemo(
    () => ({
      pageIndex: Math.max((searchParams.page ?? 1) - 1, 0),
      pageSize: searchParams.size ?? DEFAULT_ASSESSMENT_PAGE_SIZE,
    }),
    [searchParams.page, searchParams.size],
  )

  const sorting: SortingState = useMemo(
    () => [
      {
        id: searchParams.sort ?? "createdAt",
        desc: (searchParams.dir ?? "desc") === "desc",
      },
    ],
    [searchParams.sort, searchParams.dir],
  )

  const columnFilters = useMemo(
    () => buildColumnFilters(searchParams),
    [searchParams],
  )

  const globalFilter = searchDraft ?? searchParams.q ?? ""
  const isSearchSettled =
    searchDraft === null || searchDraft.trim() === (searchParams.q ?? "")

  const assessmentsQuery = useAssessmentsQuery(
    {
      page: pagination.pageIndex,
      size: pagination.pageSize,
      search: searchParams.q,
      status: searchParams.status,
      windowState: searchParams.windowState,
      sortBy: searchParams.sort ?? "createdAt",
      sortDir: searchParams.dir ?? "desc",
    },
    isSearchSettled,
  )

  const pageData = assessmentsQuery.data
  const assessments = pageData?.items ?? EMPTY_TABLE_DATA

  useEffect(() => {
    onTotalElementsChange?.(pageData?.totalElements)
  }, [pageData?.totalElements, onTotalElementsChange])

  useEffect(() => {
    if (
      !assessmentsQuery.isPlaceholderData &&
      pageData &&
      pageData.totalPages > 0 &&
      pagination.pageIndex >= pageData.totalPages
    ) {
      onSearchPatch(
        {
          page: pageData.totalPages <= 1 ? undefined : pageData.totalPages,
        },
        true,
      )
    }
  }, [
    assessmentsQuery.isPlaceholderData,
    pageData,
    pagination.pageIndex,
    onSearchPatch,
  ])

  const deleteMutation = useDeleteAssessmentMutation()
  const unpublishMutation = useUnpublishAssessmentMutation()
  const archiveMutation = useArchiveAssessmentMutation()

  const isMutationPending =
    deleteMutation.isPending ||
    unpublishMutation.isPending ||
    archiveMutation.isPending

  const columns = useMemo(
    () =>
      assessmentColumnHelper.columns([
        assessmentColumnHelper.accessor("title", {
          meta: { label: "Title" },
          header: ({ header }) => <header.SortHeader title="Title" />,
          cell: ({ row }) => {
            const item = row.original
            return (
              <div className="min-w-0 max-w-sm space-y-0.5 py-0.5">
                <p className="truncate text-sm font-medium text-foreground">
                  {item.title}
                </p>
                <p className="text-[11px] text-muted-foreground tabular-nums">
                  {item.durationMinutes} min duration
                </p>
              </div>
            )
          },
        }),
        assessmentColumnHelper.accessor("status", {
          enableSorting: false,
          meta: { label: "Status" },
          filterFn: "arrIncludesSome",
          header: "Status",
          cell: ({ cell }) => <cell.Badge variants={STATUS_BADGE_VARIANTS} />,
        }),
        assessmentColumnHelper.accessor("windowState", {
          enableSorting: false,
          meta: { label: "Window" },
          filterFn: "arrIncludesSome",
          header: "Window",
          cell: ({ cell }) => <cell.Badge variants={WINDOW_BADGE_VARIANTS} />,
        }),
        assessmentColumnHelper.accessor("questionCount", {
          enableSorting: false,
          meta: { label: "Questions", align: "right" },
          header: "Questions",
          cell: ({ cell }) => (
            <span className="text-sm font-medium tabular-nums">
              {cell.getValue()}
            </span>
          ),
        }),
        assessmentColumnHelper.accessor("totalMarks", {
          enableSorting: false,
          meta: { label: "Total Marks", align: "right" },
          header: "Total Marks",
          cell: ({ cell }) => (
            <span className="text-sm text-muted-foreground tabular-nums">
              {cell.getValue()}
            </span>
          ),
        }),
        assessmentColumnHelper.accessor("startsAt", {
          meta: { label: "Schedule" },
          sortFn: "datetime",
          header: ({ header }) => <header.SortHeader title="Schedule" />,
          cell: ({ row }) => {
            const item = row.original
            if (!item.startsAt && !item.endsAt) {
              return (
                <span className="text-xs text-muted-foreground/75">
                  Not scheduled
                </span>
              )
            }
            return (
              <div className="space-y-0.5 text-xs text-muted-foreground">
                <div>{formatInTimeZone(item.startsAt, browserTimeZone)}</div>
                <div className="text-[11px] text-muted-foreground/80">
                  to {formatInTimeZone(item.endsAt, browserTimeZone)}
                </div>
              </div>
            )
          },
        }),
        assessmentColumnHelper.accessor("updatedAt", {
          meta: { label: "Updated" },
          sortFn: "datetime",
          header: ({ header }) => <header.SortHeader title="Updated" />,
          cell: ({ cell }) => <cell.Date preset="short" />,
        }),
        assessmentColumnHelper.display({
          id: "actions",
          enableSorting: false,
          enableHiding: false,
          meta: {
            label: "Actions",
            align: "right",
            headerClassName: "w-14",
            cellClassName: "w-14",
          },
          cell: ({ row }) => {
            const target = row.original
            const canOpen = Boolean(onOpenAssessment)

            return (
              <TableRowActions label={`Actions for assessment ${target.title}`}>
                {target.status === "DRAFT" && (
                  <>
                    <TableRowActionItem
                      disabled={!canOpen}
                      onClick={() => onOpenAssessment?.(target.id)}
                    >
                      <PencilIcon />
                      <span>Edit</span>
                    </TableRowActionItem>
                    <TableRowActionSeparator />
                    <TableRowActionItem
                      variant="destructive"
                      onClick={() => {
                        setActionError(null)
                        setPendingAction({ type: "delete", assessment: target })
                      }}
                    >
                      <Trash2Icon />
                      <span>Delete</span>
                    </TableRowActionItem>
                  </>
                )}

                {target.status === "PUBLISHED" && (
                  <>
                    <TableRowActionItem
                      disabled={!canOpen}
                      onClick={() => onOpenAssessment?.(target.id)}
                    >
                      <EyeIcon />
                      <span>View</span>
                    </TableRowActionItem>
                    <TableRowActionItem
                      onClick={() => {
                        setActionError(null)
                        setPendingAction({
                          type: "unpublish",
                          assessment: target,
                        })
                      }}
                    >
                      <RotateCcwIcon />
                      <span>Unpublish</span>
                    </TableRowActionItem>
                    <TableRowActionSeparator />
                    <TableRowActionItem
                      variant="destructive"
                      onClick={() => {
                        setActionError(null)
                        setPendingAction({ type: "archive", assessment: target })
                      }}
                    >
                      <ArchiveIcon />
                      <span>Archive</span>
                    </TableRowActionItem>
                  </>
                )}

                {target.status === "ARCHIVED" && (
                  <TableRowActionItem
                    disabled={!canOpen}
                    onClick={() => onOpenAssessment?.(target.id)}
                  >
                    <EyeIcon />
                    <span>View</span>
                  </TableRowActionItem>
                )}
              </TableRowActions>
            )
          },
        }),
      ]),
    [browserTimeZone, onOpenAssessment],
  )

  const handlePaginationChange = useCallback(
    (updater: Updater<PaginationState>) => {
      const next = typeof updater === "function" ? updater(pagination) : updater
      onSearchPatch({
        page: next.pageIndex <= 0 ? undefined : next.pageIndex + 1,
        size:
          next.pageSize === DEFAULT_ASSESSMENT_PAGE_SIZE
            ? undefined
            : next.pageSize,
      })
    },
    [pagination, onSearchPatch],
  )

  const handleSortingChange = useCallback(
    (updater: Updater<SortingState>) => {
      const next = typeof updater === "function" ? updater(sorting) : updater
      const firstSort = next[0]
      if (!firstSort) {
        onSearchPatch({ sort: undefined, dir: undefined, page: undefined })
        return
      }
      const nextSort = ALLOWED_ASSESSMENT_SORT_FIELDS.has(
        firstSort.id as AssessmentSortField,
      )
        ? (firstSort.id as AssessmentSortField)
        : "createdAt"
      const nextDir: "asc" | "desc" = firstSort.desc ? "desc" : "asc"
      if (nextSort === "createdAt" && nextDir === "desc") {
        onSearchPatch({ sort: undefined, dir: undefined, page: undefined })
      } else {
        onSearchPatch({ sort: nextSort, dir: nextDir, page: undefined })
      }
    },
    [sorting, onSearchPatch],
  )

  const handleColumnFiltersChange = useCallback(
    (updater: Updater<ColumnFiltersState>) => {
      const next =
        typeof updater === "function" ? updater(columnFilters) : updater
      const nextStatus = extractFirstFilterValue(next, "status") as
        | AssessmentsSearchParams["status"]
        | undefined
      const nextWindowState = extractFirstFilterValue(next, "windowState") as
        | AssessmentsSearchParams["windowState"]
        | undefined

      onSearchPatch({
        status: nextStatus,
        windowState: nextWindowState,
        page: undefined,
      })
    },
    [columnFilters, onSearchPatch],
  )

  const handleGlobalFilterChange = useCallback(
    (updater: Updater<string>) => {
      const currentValue = searchDraft ?? searchParams.q ?? ""
      const next = typeof updater === "function" ? updater(currentValue) : updater
      setSearchDraft(next)
    },
    [searchDraft, searchParams.q],
  )

  const tableOptions = useMemo(
    () => ({
      data: assessments,
      columns,
      getRowId: (row: AssessmentSummary) => row.id,
      manualPagination: true,
      manualSorting: true,
      manualFiltering: true,
      rowCount: pageData?.totalElements ?? 0,
      pageCount: pageData?.totalPages ?? 0,
      state: {
        pagination,
        sorting,
        columnFilters,
        globalFilter,
      },
      onPaginationChange: handlePaginationChange,
      onSortingChange: handleSortingChange,
      onColumnFiltersChange: handleColumnFiltersChange,
      onGlobalFilterChange: handleGlobalFilterChange,
    }),
    [
      assessments,
      columns,
      pageData?.totalElements,
      pageData?.totalPages,
      pagination,
      sorting,
      columnFilters,
      globalFilter,
      handlePaginationChange,
      handleSortingChange,
      handleColumnFiltersChange,
      handleGlobalFilterChange,
    ],
  )

  const table = useAppTable(tableOptions)

  const handleConfirmAction = async () => {
    if (!pendingAction) {
      return
    }
    setActionError(null)
    try {
      switch (pendingAction.type) {
        case "delete": {
          await deleteMutation.mutateAsync(pendingAction.assessment.id)
          if (assessments.length === 1 && pagination.pageIndex > 0) {
            onSearchPatch({
              page: pagination.pageIndex <= 1 ? undefined : pagination.pageIndex,
            })
          }
          notify.success("Assessment deleted", {
            description: `"${pendingAction.assessment.title}" has been deleted.`,
          })
          break
        }
        case "unpublish": {
          await unpublishMutation.mutateAsync({
            assessmentId: pendingAction.assessment.id,
            input: { lockVersion: pendingAction.assessment.lockVersion },
          })
          notify.success("Assessment unpublished", {
            description: `"${pendingAction.assessment.title}" returned to draft.`,
          })
          break
        }
        case "archive": {
          await archiveMutation.mutateAsync({
            assessmentId: pendingAction.assessment.id,
            input: { lockVersion: pendingAction.assessment.lockVersion },
          })
          notify.success("Assessment archived", {
            description: `"${pendingAction.assessment.title}" is now archived.`,
          })
          break
        }
      }
      setPendingAction(null)
    } catch (error) {
      const parsed = parseApiError(error)
      const message =
        parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
        parsed.status === 429
          ? formatRateLimitMessage(parsed)
          : parsed.message
      setActionError(message)
      notify.error("Action failed", { description: message })
    }
  }

  const errorMessage = assessmentsQuery.isError
    ? parseApiError(assessmentsQuery.error).message
    : null

  return (
    <div className="min-w-0 space-y-4">
      <table.AppTable>
        <TableBase
          isLoading={assessmentsQuery.isPending}
          isFetching={assessmentsQuery.isFetching}
          error={errorMessage}
          onRetry={() => void assessmentsQuery.refetch()}
        >
          <table.Toolbar
            onReset={() => {
              setSearchDraft(null)
              onSearchPatch({
                q: undefined,
                status: undefined,
                windowState: undefined,
                page: undefined,
              })
            }}
          >
            <table.Search placeholder="Search assessment titles..." />
            <table.FacetedFilter
              columnId="status"
              title="Status"
              options={STATUS_FILTER_OPTIONS}
              multiSelect={false}
              showCounts={false}
            />
            <table.FacetedFilter
              columnId="windowState"
              title="Window"
              options={WINDOW_FILTER_OPTIONS}
              multiSelect={false}
              showCounts={false}
            />
            <table.ViewOptions />
          </table.Toolbar>

          <table.Content
            emptyIcon={<ClipboardListIcon />}
            emptyTitle="No matching assessments"
            emptyDescription="No assessments match the active search or filters yet."
            onRowClick={
              onOpenAssessment ? (row) => onOpenAssessment(row.id) : undefined
            }
          />

          <table.Pagination />
        </TableBase>
      </table.AppTable>

      <AssessmentActionDialog
        action={pendingAction}
        isPending={isMutationPending}
        errorMessage={actionError}
        onOpenChange={(open) => {
          if (!open && !isMutationPending) {
            setActionError(null)
            setPendingAction(null)
          }
        }}
        onConfirm={handleConfirmAction}
      />
    </div>
  )
}
