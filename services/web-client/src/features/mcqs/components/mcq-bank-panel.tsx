import { useCallback, useEffect, useMemo, useState } from "react"
import type {
  ColumnFiltersState,
  PaginationState,
  RowSelectionState,
  SortingState,
  Updater,
} from "@tanstack/react-table"
import {
  ArchiveIcon,
  CheckCircle2Icon,
  CheckIcon,
  CopyIcon,
  EyeIcon,
  FileEditIcon,
  FolderInputIcon,
  ListChecksIcon,
  LockIcon,
  PencilIcon,
  Trash2Icon,
  XIcon,
} from "lucide-react"
import {
  EMPTY_TABLE_DATA,
  TableBase,
  TableRowActionItem,
  TableRowActionSeparator,
  TableRowActionSub,
  TableRowActionSubContent,
  TableRowActionSubTrigger,
  TableRowActions,
  createAppColumnHelper,
  createSelectionColumn,
  useAppTable,
  type TableBadgeOption,
  type TableFacetedFilterOption,
} from "@/components/table"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { DuplicateMcqDialog } from "@/features/mcqs/components/duplicate-mcq-dialog"
import {
  McqActionDialog,
  type PendingMcqAction,
} from "@/features/mcqs/components/mcq-action-dialog"
import { McqDetailDialog } from "@/features/mcqs/components/mcq-detail-dialog"
import {
  useBulkDeleteMcqsMutation,
  useBulkUpdateMcqStatusMutation,
  useBulkUpdateMcqTopicMutation,
  useDeleteMcqMutation,
  useMcqsQuery,
  useUpdateMcqStatusMutation,
} from "@/features/mcqs/hooks/use-mcqs-queries"
import type {
  McqDifficulty,
  McqStatus,
  McqSummary,
} from "@/features/mcqs/types/mcq"
import {
  ALLOWED_MCQ_SORT_FIELDS,
  DEFAULT_MCQ_PAGE_SIZE,
  type McqSortField,
  type McqsSearchParams,
} from "@/features/mcqs/utils/mcq-search"
import type { TopicNode } from "@/features/topics/types/topic"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const ALL_STATUSES: readonly McqStatus[] = ["DRAFT", "PUBLISHED", "ARCHIVED"]

const DIFFICULTY_BADGE_VARIANTS: Record<string, TableBadgeOption> = {
  EASY: { label: "Easy", variant: "secondary" },
  MEDIUM: { label: "Medium", variant: "outline" },
  HARD: { label: "Hard", variant: "destructive" },
}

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

const DIFFICULTY_FILTER_OPTIONS: readonly TableFacetedFilterOption[] = [
  { label: "Easy", value: "EASY" },
  { label: "Medium", value: "MEDIUM" },
  { label: "Hard", value: "HARD" },
]

const STATUS_FILTER_OPTIONS: readonly TableFacetedFilterOption[] = [
  { label: "Draft", value: "DRAFT" },
  { label: "Published", value: "PUBLISHED" },
  { label: "Archived", value: "ARCHIVED" },
]

const mcqColumnHelper = createAppColumnHelper<McqSummary>()

function summarizePromptMarkdown(markdown: string): string {
  const plain = markdown
    .replace(/!\[[^\]]*\]\([^)]*\)/g, " [Image] ")
    .replace(/<img\b[^>]*>/gi, " [Image] ")
    .replace(/```[\s\S]*?```/g, " [Code] ")
    .replace(/`([^`]*)`/g, "$1")
    .replace(/<[^>]+>/g, " ")
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/[*_~>]+/g, "")
    .replace(/\s+/g, " ")
    .trim()
  return plain || "Question"
}

function buildColumnFilters(searchParams: McqsSearchParams): ColumnFiltersState {
  const filters: ColumnFiltersState = []
  if (searchParams.difficulty) {
    filters.push({ id: "difficulty", value: [searchParams.difficulty] })
  }
  if (searchParams.status) {
    filters.push({ id: "status", value: [searchParams.status] })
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

export interface McqBankPanelProps {
  searchParams: McqsSearchParams
  onSearchPatch: (patch: Partial<McqsSearchParams>, replace?: boolean) => void
  roots: TopicNode[]
  onEditMcq: (mcqId: string) => void
  onTotalElementsChange?: (totalElements: number | undefined) => void
}

export function McqBankPanel({
  searchParams,
  onSearchPatch,
  roots,
  onEditMcq,
  onTotalElementsChange,
}: McqBankPanelProps) {
  const [searchDraft, setSearchDraft] = useState<string | null>(null)
  const [previewMcqId, setPreviewMcqId] = useState<string | null>(null)
  const [duplicatingMcq, setDuplicatingMcq] = useState<McqSummary | null>(null)
  const [pendingAction, setPendingAction] = useState<PendingMcqAction | null>(
    null,
  )
  const [actionError, setActionError] = useState<string | null>(null)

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
      pageSize: searchParams.size ?? DEFAULT_MCQ_PAGE_SIZE,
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

  // Scope rowSelection strictly to the active filter + page so hidden rows
  // from another page or filter can never stay selected or be deleted accidentally.
  const selectionScopeKey = useMemo(
    () =>
      JSON.stringify({
        page: pagination.pageIndex,
        size: pagination.pageSize,
        q: (searchDraft ?? searchParams.q ?? "").trim(),
        topicId: searchParams.topicId ?? "",
        difficulty: searchParams.difficulty ?? "",
        status: searchParams.status ?? "",
        sort: searchParams.sort ?? "createdAt",
        dir: searchParams.dir ?? "desc",
      }),
    [
      pagination.pageIndex,
      pagination.pageSize,
      searchDraft,
      searchParams.q,
      searchParams.topicId,
      searchParams.difficulty,
      searchParams.status,
      searchParams.sort,
      searchParams.dir,
    ],
  )

  const [scopedSelection, setScopedSelection] = useState<{
    scopeKey: string
    selection: RowSelectionState
  }>({
    scopeKey: selectionScopeKey,
    selection: {},
  })

  const rowSelection: RowSelectionState = useMemo(
    () =>
      scopedSelection.scopeKey === selectionScopeKey
        ? scopedSelection.selection
        : {},
    [scopedSelection, selectionScopeKey],
  )

  const clearSelection = useCallback(() => {
    setScopedSelection({ scopeKey: selectionScopeKey, selection: {} })
  }, [selectionScopeKey])

  const handleRowSelectionChange = useCallback(
    (updater: Updater<RowSelectionState>) => {
      setScopedSelection((prev) => {
        const current =
          prev.scopeKey === selectionScopeKey ? prev.selection : {}
        const next = typeof updater === "function" ? updater(current) : updater
        return { scopeKey: selectionScopeKey, selection: next }
      })
    },
    [selectionScopeKey],
  )

  const mcqsQuery = useMcqsQuery(
    {
      page: pagination.pageIndex,
      size: pagination.pageSize,
      search: searchParams.q,
      topicId: searchParams.topicId,
      difficulty: searchParams.difficulty,
      status: searchParams.status,
      sortBy: searchParams.sort ?? "createdAt",
      sortDir: searchParams.dir ?? "desc",
    },
    isSearchSettled,
  )

  const mcqsPage = mcqsQuery.data
  const mcqs = mcqsPage?.items ?? EMPTY_TABLE_DATA

  useEffect(() => {
    onTotalElementsChange?.(mcqsPage?.totalElements)
  }, [mcqsPage?.totalElements, onTotalElementsChange])

  useEffect(() => {
    if (
      !mcqsQuery.isPlaceholderData &&
      mcqsPage &&
      mcqsPage.totalPages > 0 &&
      pagination.pageIndex >= mcqsPage.totalPages
    ) {
      onSearchPatch(
        {
          page: mcqsPage.totalPages <= 1 ? undefined : mcqsPage.totalPages,
        },
        true,
      )
    }
  }, [
    mcqsPage,
    mcqsQuery.isPlaceholderData,
    pagination.pageIndex,
    onSearchPatch,
  ])

  const updateStatusMutation = useUpdateMcqStatusMutation()
  const deleteMutation = useDeleteMcqMutation()
  const bulkDeleteMutation = useBulkDeleteMcqsMutation()
  const bulkStatusMutation = useBulkUpdateMcqStatusMutation()
  const bulkTopicMutation = useBulkUpdateMcqTopicMutation()

  const isMutationPending =
    updateStatusMutation.isPending ||
    deleteMutation.isPending ||
    bulkDeleteMutation.isPending ||
    bulkStatusMutation.isPending ||
    bulkTopicMutation.isPending

  const handleQuickStatusChange = useCallback(
    async (target: McqSummary, nextStatus: McqStatus) => {
      try {
        await updateStatusMutation.mutateAsync({
          mcqId: target.id,
          input: {
            status: nextStatus,
            lockVersion: target.lockVersion,
          },
        })
        notify.success("Status updated", {
          description: `MCQ set to ${nextStatus}.`,
        })
      } catch (error) {
        const parsed = parseApiError(error)
        const message =
          parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
          parsed.status === 429
            ? formatRateLimitMessage(parsed)
            : parsed.message
        notify.error("Could not update status", { description: message })
      }
    },
    [updateStatusMutation],
  )

  const columns = useMemo(
    () =>
      mcqColumnHelper.columns([
        createSelectionColumn<McqSummary>(),
      mcqColumnHelper.accessor((row) => summarizePromptMarkdown(row.promptMarkdown), {
        id: "question",
        enableSorting: false,
        meta: { label: "Question" },
        header: "Question",
        cell: ({ row }) => {
          const item = row.original
          const summary = summarizePromptMarkdown(item.promptMarkdown)
          return (
            <div className="min-w-0 max-w-md space-y-1 py-0.5">
              <p className="truncate text-sm font-medium text-foreground">
                {summary}
              </p>
              <div className="flex flex-wrap items-center gap-1.5 text-[11px] text-muted-foreground">
                <span>
                  {item.selectionMode === "MULTI" ? "Multi-select" : "Single choice"}
                </span>
                <span>·</span>
                <span>{item.optionCount} options</span>
                {item.usedInPublishedAssessment && (
                  <>
                    <span>·</span>
                    <span className="inline-flex items-center gap-1 font-medium text-amber-600 dark:text-amber-400">
                      <LockIcon className="size-3" />
                      In published assessment
                    </span>
                  </>
                )}
              </div>
            </div>
          )
        },
      }),
      mcqColumnHelper.accessor("topicName", {
        enableSorting: false,
        meta: { label: "Topic" },
        header: "Topic",
        cell: ({ cell }) => (
          <Badge variant="outline" className="max-w-44 truncate font-normal">
            {cell.getValue()}
          </Badge>
        ),
      }),
      mcqColumnHelper.accessor("difficulty", {
        meta: { label: "Difficulty" },
        filterFn: "arrIncludesSome",
        header: ({ header }) => <header.SortHeader title="Difficulty" />,
        cell: ({ cell }) => <cell.Badge variants={DIFFICULTY_BADGE_VARIANTS} />,
      }),
      mcqColumnHelper.accessor("status", {
        meta: { label: "Status" },
        filterFn: "arrIncludesSome",
        header: ({ header }) => <header.SortHeader title="Status" />,
        cell: ({ cell }) => <cell.Badge variants={STATUS_BADGE_VARIANTS} />,
      }),
      mcqColumnHelper.accessor("updatedAt", {
        meta: { label: "Updated" },
        sortFn: "datetime",
        header: ({ header }) => <header.SortHeader title="Updated" />,
        cell: ({ cell }) => <cell.Date preset="short" />,
      }),
      mcqColumnHelper.accessor("createdAt", {
        meta: { label: "Created" },
        sortFn: "datetime",
        header: ({ header }) => <header.SortHeader title="Created" />,
        cell: ({ cell }) => <cell.Date preset="short" />,
      }),
      mcqColumnHelper.display({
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
          return (
            <TableRowActions label={`Actions for MCQ ${target.id}`}>
              <TableRowActionItem onClick={() => setPreviewMcqId(target.id)}>
                <EyeIcon />
                <span>Preview</span>
              </TableRowActionItem>

              <TableRowActionItem
                disabled={target.usedInPublishedAssessment}
                onClick={() => onEditMcq(target.id)}
              >
                <PencilIcon />
                <span>Edit</span>
              </TableRowActionItem>

              <TableRowActionItem onClick={() => setDuplicatingMcq(target)}>
                <CopyIcon />
                <span>Duplicate</span>
              </TableRowActionItem>

              <TableRowActionSeparator />

              <TableRowActionSub>
                <TableRowActionSubTrigger>
                  <FileEditIcon />
                  <span>Set status</span>
                </TableRowActionSubTrigger>
                <TableRowActionSubContent>
                  {ALL_STATUSES.map((statusOption) => {
                    const isCurrent = target.status === statusOption
                    return (
                      <TableRowActionItem
                        key={statusOption}
                        disabled={isCurrent}
                        onClick={() =>
                          void handleQuickStatusChange(target, statusOption)
                        }
                      >
                        <span className="flex-1">{statusOption}</span>
                        {isCurrent && (
                          <CheckIcon className="size-3.5 text-primary" />
                        )}
                      </TableRowActionItem>
                    )
                  })}
                </TableRowActionSubContent>
              </TableRowActionSub>

              <TableRowActionSeparator />

              <TableRowActionItem
                variant="destructive"
                disabled={target.usedInPublishedAssessment}
                onClick={() => {
                  setActionError(null)
                  setPendingAction({ type: "delete", mcq: target })
                }}
              >
                <Trash2Icon />
                <span>Delete</span>
              </TableRowActionItem>
            </TableRowActions>
          )
        },
      }),
      ]),
    [handleQuickStatusChange, onEditMcq],
  )

  const handlePaginationChange = useCallback(
    (updater: Updater<PaginationState>) => {
      const next = typeof updater === "function" ? updater(pagination) : updater
      onSearchPatch({
        page: next.pageIndex <= 0 ? undefined : next.pageIndex + 1,
        size: next.pageSize === DEFAULT_MCQ_PAGE_SIZE ? undefined : next.pageSize,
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
      const field = ALLOWED_MCQ_SORT_FIELDS.has(firstSort.id as McqSortField)
        ? (firstSort.id as McqSortField)
        : "createdAt"
      const dir = firstSort.desc ? "desc" : "asc"
      onSearchPatch({
        sort: field === "createdAt" && dir === "desc" ? undefined : field,
        dir: field === "createdAt" && dir === "desc" ? undefined : dir,
        page: undefined,
      })
    },
    [sorting, onSearchPatch],
  )

  const handleColumnFiltersChange = useCallback(
    (updater: Updater<ColumnFiltersState>) => {
      const next =
        typeof updater === "function" ? updater(columnFilters) : updater
      const nextDifficulty = extractFirstFilterValue(next, "difficulty") as
        | McqDifficulty
        | undefined
      const nextStatus = extractFirstFilterValue(next, "status") as
        | McqStatus
        | undefined

      onSearchPatch({
        difficulty: nextDifficulty,
        status: nextStatus,
        page: undefined,
      })
    },
    [columnFilters, onSearchPatch],
  )

  const handleGlobalFilterChange = useCallback(
    (updater: Updater<string>) => {
      const current = globalFilter
      const next = typeof updater === "function" ? updater(current) : updater
      if (next.trim() === "" && (searchParams.q ?? "") !== "") {
        setSearchDraft(null)
        onSearchPatch({ q: undefined, page: undefined })
        return
      }
      setSearchDraft(next)
    },
    [globalFilter, onSearchPatch, searchParams.q],
  )

  const tableOptions = useMemo(
    () => ({
      data: mcqs,
      columns,
      getRowId: (row: McqSummary) => row.id,
      enableRowSelection: true,
      manualPagination: true,
      manualFiltering: true,
      manualSorting: true,
      rowCount: mcqsPage?.totalElements ?? 0,
      pageCount: mcqsPage?.totalPages ?? 0,
      initialState: {
        columnVisibility: {
          updatedAt: false,
        },
      },
      state: {
        pagination,
        sorting,
        columnFilters,
        globalFilter,
        rowSelection,
      },
      onPaginationChange: handlePaginationChange,
      onSortingChange: handleSortingChange,
      onColumnFiltersChange: handleColumnFiltersChange,
      onGlobalFilterChange: handleGlobalFilterChange,
      onRowSelectionChange: handleRowSelectionChange,
    }),
    [
      mcqs,
      columns,
      mcqsPage?.totalElements,
      mcqsPage?.totalPages,
      pagination,
      sorting,
      columnFilters,
      globalFilter,
      rowSelection,
      handlePaginationChange,
      handleSortingChange,
      handleColumnFiltersChange,
      handleGlobalFilterChange,
      handleRowSelectionChange,
    ],
  )

  const table = useAppTable(tableOptions)
  const selectedRows = mcqs.filter((item) => Boolean(rowSelection[item.id]))
  const lockedSelectedCount = selectedRows.filter(
    (item) => item.usedInPublishedAssessment,
  ).length

  const handleConfirmAction = async (options?: { targetTopicId?: string }) => {
    if (!pendingAction) {
      return
    }
    setActionError(null)
    try {
      switch (pendingAction.type) {
        case "delete": {
          await deleteMutation.mutateAsync(pendingAction.mcq.id)
          if (previewMcqId === pendingAction.mcq.id) {
            setPreviewMcqId(null)
          }
          clearSelection()
          if (mcqs.length === 1 && pagination.pageIndex > 0) {
            onSearchPatch({
              page:
                pagination.pageIndex <= 1 ? undefined : pagination.pageIndex,
            })
          }
          notify.success("MCQ deleted", {
            description: "The question has been removed.",
          })
          break
        }
        case "bulk-delete": {
          const ids = pendingAction.mcqs.map((item) => item.id)
          const res = await bulkDeleteMutation.mutateAsync(ids)
          clearSelection()
          if (ids.length >= mcqs.length && pagination.pageIndex > 0) {
            onSearchPatch({
              page:
                pagination.pageIndex <= 1 ? undefined : pagination.pageIndex,
            })
          }
          notify.success("MCQs deleted", {
            description: `Removed ${res.affectedCount} question${res.affectedCount === 1 ? "" : "s"}.`,
          })
          break
        }
        case "bulk-status": {
          const ids = pendingAction.mcqs.map((item) => item.id)
          const res = await bulkStatusMutation.mutateAsync({
            ids,
            status: pendingAction.nextStatus,
          })
          clearSelection()
          notify.success("Statuses updated", {
            description: `Set ${res.affectedCount} question${res.affectedCount === 1 ? "" : "s"} to ${pendingAction.nextStatus}.`,
          })
          break
        }
        case "bulk-topic": {
          if (!options?.targetTopicId) {
            return
          }
          const ids = pendingAction.mcqs.map((item) => item.id)
          const res = await bulkTopicMutation.mutateAsync({
            ids,
            topicId: options.targetTopicId,
          })
          clearSelection()
          notify.success("Topics updated", {
            description: `Moved ${res.affectedCount} question${res.affectedCount === 1 ? "" : "s"}.`,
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

  const errorMessage = mcqsQuery.isError
    ? parseApiError(mcqsQuery.error).message
    : null

  return (
    <div className="min-w-0 space-y-4">
      <table.AppTable>
        <TableBase
          isLoading={mcqsQuery.isPending}
          isFetching={mcqsQuery.isFetching}
          error={errorMessage}
          onRetry={() => void mcqsQuery.refetch()}
        >
          <table.Toolbar
            onReset={() => {
              setSearchDraft(null)
              clearSelection()
              onSearchPatch({
                q: undefined,
                difficulty: undefined,
                status: undefined,
                page: undefined,
              })
            }}
          >
            <table.Search placeholder="Search question text..." />
            <table.FacetedFilter
              columnId="difficulty"
              title="Difficulty"
              options={DIFFICULTY_FILTER_OPTIONS}
              multiSelect={false}
              showCounts={false}
            />
            <table.FacetedFilter
              columnId="status"
              title="Status"
              options={STATUS_FILTER_OPTIONS}
              multiSelect={false}
              showCounts={false}
            />
            <table.ViewOptions />
          </table.Toolbar>

          {selectedRows.length > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-primary/30 bg-primary/5 px-3.5 py-2.5">
              <div className="flex flex-wrap items-center gap-2 text-xs font-medium text-foreground">
                <Badge variant="default" className="tabular-nums">
                  {selectedRows.length}
                </Badge>
                <span>
                  question{selectedRows.length === 1 ? "" : "s"} selected on
                  this page
                </span>
                {lockedSelectedCount > 0 && (
                  <span className="text-amber-600 dark:text-amber-400">
                    ({lockedSelectedCount} locked in published assessments)
                  </span>
                )}
              </div>

              <div className="flex flex-wrap items-center gap-1.5">
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  className="h-8 rounded-xl"
                  disabled={isMutationPending}
                  onClick={() => {
                    setActionError(null)
                    setPendingAction({
                      type: "bulk-status",
                      mcqs: selectedRows,
                      nextStatus: "PUBLISHED",
                    })
                  }}
                >
                  Publish
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  className="h-8 rounded-xl"
                  disabled={isMutationPending}
                  onClick={() => {
                    setActionError(null)
                    setPendingAction({
                      type: "bulk-status",
                      mcqs: selectedRows,
                      nextStatus: "DRAFT",
                    })
                  }}
                >
                  Set Draft
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  className="h-8 rounded-xl"
                  disabled={isMutationPending}
                  onClick={() => {
                    setActionError(null)
                    setPendingAction({
                      type: "bulk-status",
                      mcqs: selectedRows,
                      nextStatus: "ARCHIVED",
                    })
                  }}
                >
                  Archive
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  className="h-8 gap-1.5 rounded-xl"
                  disabled={isMutationPending}
                  onClick={() => {
                    setActionError(null)
                    setPendingAction({
                      type: "bulk-topic",
                      mcqs: selectedRows,
                      roots,
                    })
                  }}
                >
                  <FolderInputIcon className="size-3.5" />
                  Move topic
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="destructive"
                  className="h-8 gap-1.5 rounded-xl"
                  disabled={isMutationPending || lockedSelectedCount > 0}
                  title={
                    lockedSelectedCount > 0
                      ? "Deselect locked questions before deleting"
                      : undefined
                  }
                  onClick={() => {
                    setActionError(null)
                    setPendingAction({
                      type: "bulk-delete",
                      mcqs: selectedRows,
                    })
                  }}
                >
                  <Trash2Icon className="size-3.5" />
                  Delete
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  className="h-8 rounded-xl text-muted-foreground"
                  disabled={isMutationPending}
                  onClick={clearSelection}
                >
                  <XIcon />
                  Clear
                </Button>
              </div>
            </div>
          )}

          <table.Content
            emptyIcon={<ListChecksIcon />}
            emptyTitle="No matching MCQs"
            emptyDescription="Try creating a question, clearing search filters, or picking All Topics."
            onRowClick={(row) => setPreviewMcqId(row.id)}
          />

          <table.Pagination />
        </TableBase>
      </table.AppTable>

      <McqDetailDialog
        mcqId={previewMcqId}
        roots={roots}
        onOpenChange={(open) => {
          if (!open) {
            setPreviewMcqId(null)
          }
        }}
        onEdit={(detail) => onEditMcq(detail.id)}
        onDuplicate={(summary) => setDuplicatingMcq(summary)}
        onRequestDelete={(summary) => {
          setActionError(null)
          setPendingAction({ type: "delete", mcq: summary })
        }}
      />

      <DuplicateMcqDialog
        mcq={duplicatingMcq}
        roots={roots}
        onOpenChange={(open) => {
          if (!open) {
            setDuplicatingMcq(null)
          }
        }}
      />

      <McqActionDialog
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
