import { useCallback, useEffect, useMemo, useState } from "react"
import { createFileRoute } from "@tanstack/react-router"
import type {
  ColumnFiltersState,
  PaginationState,
  Row,
  RowSelectionState,
  SortingState,
  Updater,
} from "@tanstack/react-table"
import {
  CheckCircle2Icon,
  CheckIcon,
  ClockIcon,
  EyeIcon,
  PencilIcon,
  RefreshCwIcon,
  SendIcon,
  ShieldCheckIcon,
  Trash2Icon,
  UserCheckIcon,
  UserCogIcon,
  UserPlusIcon,
  UserXIcon,
  UsersIcon,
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
  TableUserCell,
  createAppColumnHelper,
  createSelectionColumn,
  useAppTable,
  type AppTableFeatures,
  type TableBadgeOption,
  type TableFacetedFilterOption,
} from "@/components/table"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { useAuth } from "@/features/auth/context/auth-context"
import type { Role, User } from "@/features/auth/types/auth"
import { CreateUserDialog } from "@/features/users/components/create-user-dialog"
import { EditUserDialog } from "@/features/users/components/edit-user-dialog"
import {
  UserActionDialog,
  type PendingUserAction,
} from "@/features/users/components/user-action-dialog"
import { UserDetailDialog } from "@/features/users/components/user-detail-dialog"
import {
  UserStatsStrip,
  type UserQuickFilterKey,
} from "@/features/users/components/user-stats-strip"
import {
  useBulkDeleteUsersMutation,
  useBulkUpdateUserStatusMutation,
  useDeleteUserMutation,
  useResendUserVerificationMutation,
  useUpdateUserRoleMutation,
  useUpdateUserStatusMutation,
  useUsersQuery,
} from "@/features/users/hooks/use-users-queries"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const ALL_ROLES: readonly Role[] = ["CANDIDATE", "CREATOR", "ADMIN"]
const ALLOWED_PAGE_SIZES = new Set([10, 20, 30, 50])
const DEFAULT_PAGE_SIZE = 10

type UserSortField =
  | "user"
  | "role"
  | "emailVerified"
  | "enabled"
  | "createdAt"

const ALLOWED_SORT_FIELDS = new Set<UserSortField>([
  "user",
  "role",
  "emailVerified",
  "enabled",
  "createdAt",
])

export interface UsersSearchParams {
  page?: number
  size?: number
  q?: string
  roles?: Role[]
  status?: "active" | "disabled"
  verified?: "verified" | "pending"
  sort?: UserSortField
  dir?: "asc" | "desc"
}

function parseRolesParam(raw: unknown): Role[] | undefined {
  const tokens: string[] = Array.isArray(raw)
    ? raw.flatMap((entry) =>
        typeof entry === "string" ? entry.split(",") : [],
      )
    : typeof raw === "string"
      ? raw.split(",")
      : []

  const normalized = Array.from(
    new Set(
      tokens
        .map((item) => item.trim().toUpperCase())
        .filter((item): item is Role =>
          ALL_ROLES.includes(item as Role),
        ),
    ),
  )

  if (normalized.length === 0 || normalized.length === ALL_ROLES.length) {
    return undefined
  }
  return normalized.sort()
}

function cleanUsersSearchParams(
  raw: Record<string, unknown>,
): UsersSearchParams {
  const result: UsersSearchParams = {}

  const rawPage = Number(raw.page)
  if (Number.isInteger(rawPage) && rawPage >= 2) {
    result.page = rawPage
  }

  const rawSize = Number(raw.size)
  if (
    Number.isInteger(rawSize) &&
    rawSize !== DEFAULT_PAGE_SIZE &&
    ALLOWED_PAGE_SIZES.has(rawSize)
  ) {
    result.size = rawSize
  }

  if (typeof raw.q === "string") {
    const trimmed = raw.q.trim()
    if (trimmed.length > 0) {
      result.q = trimmed
    }
  }

  const roles = parseRolesParam(raw.roles)
  if (roles) {
    result.roles = roles
  }

  if (raw.status === "active" || raw.status === "disabled") {
    result.status = raw.status
  }

  if (raw.verified === "verified" || raw.verified === "pending") {
    result.verified = raw.verified
  }

  if (
    typeof raw.sort === "string" &&
    ALLOWED_SORT_FIELDS.has(raw.sort as UserSortField)
  ) {
    const sortField = raw.sort as UserSortField
    const dir = raw.dir === "asc" || raw.dir === "desc" ? raw.dir : "desc"
    if (sortField !== "createdAt" || dir !== "desc") {
      result.sort = sortField
      result.dir = dir
    }
  } else if (raw.dir === "asc") {
    result.sort = "createdAt"
    result.dir = "asc"
  }

  return result
}

export const Route = createFileRoute("/admin/users")({
  validateSearch: (search: Record<string, unknown>): UsersSearchParams =>
    cleanUsersSearchParams(search),
  component: AdminUsersPage,
})

const ROLE_BADGE_VARIANTS: Record<string, TableBadgeOption> = {
  ADMIN: {
    label: "Admin",
    variant: "default",
    icon: <ShieldCheckIcon />,
  },
  CREATOR: {
    label: "Creator",
    variant: "secondary",
    icon: <UserCogIcon />,
  },
  CANDIDATE: {
    label: "Candidate",
    variant: "outline",
    icon: <UsersIcon />,
  },
}

const VERIFIED_BADGE_VARIANTS: Record<string, TableBadgeOption> = {
  true: {
    label: "Verified",
    variant: "secondary",
    icon: <CheckCircle2Icon className="text-emerald-600 dark:text-emerald-400" />,
  },
  false: {
    label: "Pending",
    variant: "outline",
    icon: <ClockIcon className="text-amber-600 dark:text-amber-400" />,
  },
}

const STATUS_BADGE_VARIANTS: Record<string, TableBadgeOption> = {
  true: {
    label: "Active",
    variant: "secondary",
    icon: <UserCheckIcon className="text-emerald-600 dark:text-emerald-400" />,
  },
  false: {
    label: "Disabled",
    variant: "destructive",
    icon: <UserXIcon />,
  },
}

const ROLE_FILTER_OPTIONS: readonly TableFacetedFilterOption[] = [
  { label: "Admin", value: "ADMIN" },
  { label: "Creator", value: "CREATOR" },
  { label: "Candidate", value: "CANDIDATE" },
]

const STATUS_FILTER_OPTIONS: readonly TableFacetedFilterOption[] = [
  { label: "Active", value: "true" },
  { label: "Disabled", value: "false" },
]

const VERIFIED_FILTER_OPTIONS: readonly TableFacetedFilterOption[] = [
  { label: "Verified", value: "true" },
  { label: "Pending", value: "false" },
]

const QUICK_FILTER_PATCHES: Record<
  UserQuickFilterKey,
  Partial<UsersSearchParams>
> = {
  all: {
    roles: undefined,
    status: undefined,
    verified: undefined,
    page: undefined,
  },
  active: {
    roles: undefined,
    status: "active",
    verified: undefined,
    page: undefined,
  },
  pending: {
    roles: undefined,
    status: undefined,
    verified: "pending",
    page: undefined,
  },
  privileged: {
    roles: ["ADMIN", "CREATOR"],
    status: undefined,
    verified: undefined,
    page: undefined,
  },
}

const userColumnHelper = createAppColumnHelper<User>()

function buildColumnFiltersFromSearch(
  search: UsersSearchParams,
): ColumnFiltersState {
  const filters: ColumnFiltersState = []
  if (search.roles && search.roles.length > 0) {
    filters.push({ id: "role", value: search.roles })
  }
  if (search.status) {
    filters.push({
      id: "enabled",
      value: [search.status === "active" ? "true" : "false"],
    })
  }
  if (search.verified) {
    filters.push({
      id: "emailVerified",
      value: [search.verified === "verified" ? "true" : "false"],
    })
  }
  return filters
}

function extractFilterValues(
  filters: ColumnFiltersState,
  columnId: string,
): string[] {
  const entry = filters.find((item) => item.id === columnId)
  return Array.isArray(entry?.value) ? entry.value.map(String) : []
}

function AdminUsersPage() {
  const urlSearch = Route.useSearch()
  const navigate = Route.useNavigate()
  const { user: currentUser } = useAuth()

  const [searchDraft, setSearchDraft] = useState<string | null>(null)
  const [rowSelection, setRowSelection] = useState<RowSelectionState>({})

  const applySearchPatch = useCallback(
    (patch: Partial<UsersSearchParams>) => {
      setRowSelection({})
      void navigate({
        search: (prev) => cleanUsersSearchParams({ ...prev, ...patch }),
        replace: true,
      })
    },
    [navigate],
  )

  useEffect(() => {
    if (searchDraft === null) {
      return
    }
    const trimmed = searchDraft.trim()
    const timerId = window.setTimeout(() => {
      setSearchDraft(null)
      applySearchPatch({
        q: trimmed.length > 0 ? trimmed : undefined,
        page: undefined,
      })
    }, 300)
    return () => window.clearTimeout(timerId)
  }, [searchDraft, applySearchPatch])

  const pagination: PaginationState = useMemo(
    () => ({
      pageIndex: Math.max((urlSearch.page ?? 1) - 1, 0),
      pageSize: urlSearch.size ?? DEFAULT_PAGE_SIZE,
    }),
    [urlSearch.page, urlSearch.size],
  )

  const sorting: SortingState = useMemo(
    () => [
      {
        id: urlSearch.sort ?? "createdAt",
        desc: (urlSearch.dir ?? "desc") === "desc",
      },
    ],
    [urlSearch.sort, urlSearch.dir],
  )

  const columnFilters: ColumnFiltersState = useMemo(
    () => buildColumnFiltersFromSearch(urlSearch),
    [urlSearch],
  )

  const globalFilter = searchDraft ?? urlSearch.q ?? ""
  const isSearchSettled =
    searchDraft === null || searchDraft.trim() === (urlSearch.q ?? "")

  const usersQuery = useUsersQuery(
    {
      page: pagination.pageIndex,
      size: pagination.pageSize,
      search: urlSearch.q,
      roles: urlSearch.roles,
      enabled:
        urlSearch.status === "active"
          ? true
          : urlSearch.status === "disabled"
            ? false
            : undefined,
      emailVerified:
        urlSearch.verified === "verified"
          ? true
          : urlSearch.verified === "pending"
            ? false
            : undefined,
      sortBy: urlSearch.sort ?? "createdAt",
      sortDir: urlSearch.dir ?? "desc",
    },
    isSearchSettled,
  )

  const updateRoleMutation = useUpdateUserRoleMutation()
  const updateStatusMutation = useUpdateUserStatusMutation()
  const deleteUserMutation = useDeleteUserMutation()
  const resendVerificationMutation = useResendUserVerificationMutation()
  const bulkStatusMutation = useBulkUpdateUserStatusMutation()
  const bulkDeleteMutation = useBulkDeleteUsersMutation()

  const [pendingAction, setPendingAction] = useState<PendingUserAction | null>(
    null,
  )
  const [selectedUserId, setSelectedUserId] = useState<string | null>(null)
  const [editingUser, setEditingUser] = useState<User | null>(null)
  const [createDialogOpen, setCreateDialogOpen] = useState(false)

  const usersPage = usersQuery.data
  const users = usersPage?.content ?? EMPTY_TABLE_DATA

  useEffect(() => {
    if (
      !usersQuery.isPlaceholderData &&
      usersPage &&
      usersPage.totalPages > 0 &&
      pagination.pageIndex >= usersPage.totalPages
    ) {
      void navigate({
        search: (prev) =>
          cleanUsersSearchParams({
            ...prev,
            page: usersPage.totalPages <= 1 ? undefined : usersPage.totalPages,
          }),
        replace: true,
      })
    }
  }, [usersPage, usersQuery.isPlaceholderData, pagination.pageIndex, navigate])

  const selectedUser = useMemo(
    () => users.find((candidate) => candidate.id === selectedUserId) ?? null,
    [users, selectedUserId],
  )

  const selectedRows = useMemo(
    () =>
      users.filter(
        (candidate) =>
          Boolean(rowSelection[candidate.id]) &&
          candidate.id !== currentUser?.id,
      ),
    [users, rowSelection, currentUser?.id],
  )

  const errorMessage = usersQuery.isError
    ? (() => {
        const parsed = parseApiError(usersQuery.error)
        return parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
          parsed.status === 429
          ? formatRateLimitMessage(parsed)
          : parsed.message
      })()
    : null

  const columns = useMemo(
    () =>
      userColumnHelper.columns([
        createSelectionColumn<User>(),
        userColumnHelper.accessor((row) => `${row.fullName} ${row.email}`, {
          id: "user",
          meta: { label: "User" },
          header: ({ header }) => <header.SortHeader title="User" />,
          cell: ({ row }) => (
            <TableUserCell
              name={row.original.fullName}
              subtitle={row.original.email}
              badge={row.original.id === currentUser?.id ? "You" : undefined}
            />
          ),
        }),
        userColumnHelper.accessor("role", {
          meta: { label: "Role" },
          filterFn: "arrIncludesSome",
          header: ({ header }) => <header.SortHeader title="Role" />,
          cell: ({ cell }) => <cell.Badge variants={ROLE_BADGE_VARIANTS} />,
        }),
        userColumnHelper.accessor((row) => String(row.emailVerified), {
          id: "emailVerified",
          meta: { label: "Verification" },
          filterFn: "arrIncludesSome",
          header: ({ header }) => <header.SortHeader title="Verification" />,
          cell: ({ cell }) => (
            <cell.Badge variants={VERIFIED_BADGE_VARIANTS} />
          ),
        }),
        userColumnHelper.accessor((row) => String(row.enabled), {
          id: "enabled",
          meta: { label: "Status" },
          filterFn: "arrIncludesSome",
          header: ({ header }) => <header.SortHeader title="Status" />,
          cell: ({ cell }) => <cell.Badge variants={STATUS_BADGE_VARIANTS} />,
        }),
        userColumnHelper.accessor("createdAt", {
          meta: { label: "Joined" },
          sortFn: "datetime",
          header: ({ header }) => <header.SortHeader title="Joined" />,
          cell: ({ cell }) => <cell.Date preset="short" />,
        }),
        userColumnHelper.display({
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
            const isSelf = target.id === currentUser?.id

            return (
              <TableRowActions label={`Actions for ${target.fullName}`}>
                <TableRowActionItem
                  onClick={() => setSelectedUserId(target.id)}
                >
                  <EyeIcon />
                  <span>View details</span>
                </TableRowActionItem>

                <TableRowActionItem
                  disabled={isSelf}
                  onClick={() => setEditingUser(target)}
                >
                  <PencilIcon />
                  <span>Edit user</span>
                </TableRowActionItem>

                {!target.emailVerified && !isSelf && (
                  <TableRowActionItem
                    onClick={() =>
                      setPendingAction({
                        type: "resend-verification",
                        user: target,
                      })
                    }
                  >
                    <SendIcon />
                    <span>Resend verification</span>
                  </TableRowActionItem>
                )}

                <TableRowActionSeparator />

                <TableRowActionSub>
                  <TableRowActionSubTrigger disabled={isSelf}>
                    <ShieldCheckIcon />
                    <span>Assign role</span>
                  </TableRowActionSubTrigger>
                  {!isSelf && (
                    <TableRowActionSubContent>
                      {ALL_ROLES.map((roleOption) => {
                        const isCurrentRole = target.role === roleOption

                        return (
                          <TableRowActionItem
                            key={roleOption}
                            disabled={isCurrentRole}
                            onClick={() =>
                              setPendingAction({
                                type: "role",
                                user: target,
                                nextRole: roleOption,
                              })
                            }
                          >
                            <span className="flex-1">{roleOption}</span>
                            {isCurrentRole && (
                              <CheckIcon className="text-primary" />
                            )}
                          </TableRowActionItem>
                        )
                      })}
                    </TableRowActionSubContent>
                  )}
                </TableRowActionSub>

                <TableRowActionItem
                  disabled={isSelf}
                  onClick={() =>
                    setPendingAction({
                      type: "status",
                      user: target,
                      nextEnabled: !target.enabled,
                    })
                  }
                >
                  {target.enabled ? <UserXIcon /> : <UserCheckIcon />}
                  <span>
                    {target.enabled ? "Disable account" : "Enable account"}
                  </span>
                </TableRowActionItem>

                <TableRowActionSeparator />

                <TableRowActionItem
                  variant="destructive"
                  disabled={isSelf}
                  onClick={() =>
                    setPendingAction({
                      type: "delete",
                      user: target,
                    })
                  }
                >
                  <Trash2Icon />
                  <span>Delete user</span>
                </TableRowActionItem>
              </TableRowActions>
            )
          },
        }),
      ]),
    [currentUser?.id],
  )

  const handlePaginationChange = useCallback(
    (updater: Updater<PaginationState>) => {
      const next = typeof updater === "function" ? updater(pagination) : updater
      applySearchPatch({
        page: next.pageIndex <= 0 ? undefined : next.pageIndex + 1,
        size: next.pageSize === DEFAULT_PAGE_SIZE ? undefined : next.pageSize,
      })
    },
    [pagination, applySearchPatch],
  )

  const handleSortingChange = useCallback(
    (updater: Updater<SortingState>) => {
      const next = typeof updater === "function" ? updater(sorting) : updater
      const firstSort = next[0]
      if (!firstSort) {
        applySearchPatch({
          sort: undefined,
          dir: undefined,
          page: undefined,
        })
        return
      }
      const field = ALLOWED_SORT_FIELDS.has(firstSort.id as UserSortField)
        ? (firstSort.id as UserSortField)
        : "createdAt"
      const dir = firstSort.desc ? "desc" : "asc"
      applySearchPatch({
        sort: field === "createdAt" && dir === "desc" ? undefined : field,
        dir: field === "createdAt" && dir === "desc" ? undefined : dir,
        page: undefined,
      })
    },
    [sorting, applySearchPatch],
  )

  const handleColumnFiltersChange = useCallback(
    (updater: Updater<ColumnFiltersState>) => {
      const next =
        typeof updater === "function" ? updater(columnFilters) : updater
      const roles = extractFilterValues(next, "role")
      const enabledValues = extractFilterValues(next, "enabled")
      const verifiedValues = extractFilterValues(next, "emailVerified")

      applySearchPatch({
        roles: parseRolesParam(roles),
        status:
          enabledValues.length === 1
            ? enabledValues[0] === "true"
              ? "active"
              : "disabled"
            : undefined,
        verified:
          verifiedValues.length === 1
            ? verifiedValues[0] === "true"
              ? "verified"
              : "pending"
            : undefined,
        page: undefined,
      })
    },
    [columnFilters, applySearchPatch],
  )

  const handleGlobalFilterChange = useCallback(
    (updater: Updater<string>) => {
      const next =
        typeof updater === "function" ? updater(globalFilter) : updater
      if (next.trim().length === 0) {
        setSearchDraft(null)
        applySearchPatch({ q: undefined, page: undefined })
        return
      }

      setSearchDraft(next)
    },
    [globalFilter, applySearchPatch],
  )

  const tableOptions = useMemo(
    () => ({
      data: users,
      columns,
      getRowId: (row: User) => row.id,
      enableRowSelection: (row: Row<AppTableFeatures, User>) =>
        row.original.id !== currentUser?.id,
      manualPagination: true,
      manualFiltering: true,
      manualSorting: true,
      rowCount: usersPage?.totalElements ?? 0,
      pageCount: usersPage?.totalPages ?? 0,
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
      onRowSelectionChange: setRowSelection,
    }),
    [
      users,
      columns,
      currentUser?.id,
      usersPage?.totalElements,
      usersPage?.totalPages,
      pagination,
      sorting,
      columnFilters,
      globalFilter,
      rowSelection,
      handlePaginationChange,
      handleSortingChange,
      handleColumnFiltersChange,
      handleGlobalFilterChange,
    ],
  )

  const table = useAppTable(tableOptions)

  const quickFilter: UserQuickFilterKey = useMemo(() => {
    if (!urlSearch.roles && !urlSearch.status && !urlSearch.verified) {
      return "all"
    }
    if (
      urlSearch.status === "active" &&
      !urlSearch.roles &&
      !urlSearch.verified
    ) {
      return "active"
    }
    if (
      urlSearch.verified === "pending" &&
      !urlSearch.roles &&
      !urlSearch.status
    ) {
      return "pending"
    }
    if (
      urlSearch.roles?.length === 2 &&
      urlSearch.roles.includes("ADMIN") &&
      urlSearch.roles.includes("CREATOR") &&
      !urlSearch.status &&
      !urlSearch.verified
    ) {
      return "privileged"
    }
    return "all"
  }, [urlSearch.roles, urlSearch.status, urlSearch.verified])

  const handleSelectQuickFilter = useCallback(
    (nextKey: UserQuickFilterKey) => {
      applySearchPatch(QUICK_FILTER_PATCHES[nextKey])
    },
    [applySearchPatch],
  )

  const isMutationPending =
    updateRoleMutation.isPending ||
    updateStatusMutation.isPending ||
    deleteUserMutation.isPending ||
    resendVerificationMutation.isPending ||
    bulkStatusMutation.isPending ||
    bulkDeleteMutation.isPending

  const handleConfirmAction = async () => {
    if (!pendingAction) {
      return
    }

    try {
      switch (pendingAction.type) {
        case "resend-verification": {
          await resendVerificationMutation.mutateAsync(pendingAction.user.id)
          notify.success("Verification email queued", {
            description: `Sent a new verification link to ${pendingAction.user.email}.`,
          })
          break
        }
        case "delete": {
          await deleteUserMutation.mutateAsync(pendingAction.user.id)
          if (selectedUserId === pendingAction.user.id) {
            setSelectedUserId(null)
          }
          setRowSelection((prev) => {
            const next = { ...prev }
            delete next[pendingAction.user.id]
            return next
          })
          if (users.length === 1 && pagination.pageIndex > 0) {
            applySearchPatch({
              page:
                pagination.pageIndex <= 1 ? undefined : pagination.pageIndex,
            })
          }
          notify.success("User deleted", {
            description: `${pendingAction.user.fullName} has been permanently removed.`,
          })
          break
        }
        case "bulk-delete": {
          const ids = pendingAction.users.map((u) => u.id)
          const res = await bulkDeleteMutation.mutateAsync(ids)
          if (selectedUserId && ids.includes(selectedUserId)) {
            setSelectedUserId(null)
          }
          setRowSelection({})
          if (ids.length >= users.length && pagination.pageIndex > 0) {
            applySearchPatch({
              page:
                pagination.pageIndex <= 1 ? undefined : pagination.pageIndex,
            })
          }
          notify.success("Users deleted", {
            description: `Removed ${res.affectedCount} user account${res.affectedCount === 1 ? "" : "s"}.`,
          })
          break
        }
        case "bulk-status": {
          const ids = pendingAction.users.map((u) => u.id)
          const res = await bulkStatusMutation.mutateAsync({
            ids,
            enabled: pendingAction.nextEnabled,
          })
          setRowSelection({})
          notify.success(
            pendingAction.nextEnabled
              ? "Accounts enabled"
              : "Accounts disabled",
            {
              description: `${res.affectedCount} account${res.affectedCount === 1 ? "" : "s"} ${pendingAction.nextEnabled ? "enabled" : "disabled"}.`,
            },
          )
          break
        }
        case "role": {
          const updated = await updateRoleMutation.mutateAsync({
            userId: pendingAction.user.id,
            role: pendingAction.nextRole,
          })
          notify.success("Role updated", {
            description: `${updated.fullName} is now ${updated.role}.`,
          })
          break
        }
        case "status": {
          const updated = await updateStatusMutation.mutateAsync({
            userId: pendingAction.user.id,
            enabled: pendingAction.nextEnabled,
          })
          notify.success(
            updated.enabled ? "Account enabled" : "Account disabled",
            {
              description: updated.enabled
                ? `${updated.fullName} can sign in again.`
                : `${updated.fullName} has been signed out and disabled.`,
            },
          )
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
      notify.error("Action failed", { description: message })
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="space-y-1">
          <div className="flex items-center gap-2.5">
            <h1 className="font-heading text-2xl font-semibold tracking-tight text-foreground">
              Users
            </h1>
            {usersPage && (
              <Badge variant="secondary" className="tabular-nums">
                {usersPage.stats.total}
              </Badge>
            )}
          </div>
          <p className="text-sm text-muted-foreground">
            Click a row to inspect account details, edit profiles, assign roles,
            or manage access.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            className="rounded-xl"
            disabled={usersQuery.isFetching}
            onClick={() => void usersQuery.refetch()}
          >
            <RefreshCwIcon
              className={usersQuery.isFetching ? "animate-spin" : undefined}
            />
            Refresh
          </Button>
          <Button
            type="button"
            size="sm"
            className="rounded-xl"
            onClick={() => setCreateDialogOpen(true)}
          >
            <UserPlusIcon />
            Add User
          </Button>
        </div>
      </div>

      <UserStatsStrip
        stats={usersPage?.stats}
        isLoading={usersQuery.isPending}
        activeFilter={quickFilter}
        onSelectFilter={handleSelectQuickFilter}
      />

      <table.AppTable>
        <TableBase
          isLoading={usersQuery.isPending}
          isFetching={usersQuery.isFetching}
          error={errorMessage}
          onRetry={() => void usersQuery.refetch()}
        >
          <table.Toolbar>
            <table.Search placeholder="Search by name or email..." />
            <table.FacetedFilter
              columnId="role"
              title="Role"
              options={ROLE_FILTER_OPTIONS}
              showCounts={false}
            />
            <table.FacetedFilter
              columnId="enabled"
              title="Status"
              options={STATUS_FILTER_OPTIONS}
              showCounts={false}
            />
            <table.FacetedFilter
              columnId="emailVerified"
              title="Verification"
              options={VERIFIED_FILTER_OPTIONS}
              showCounts={false}
            />
            <table.ViewOptions />
          </table.Toolbar>

          {selectedRows.length > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-primary/30 bg-primary/5 px-3.5 py-2.5">
              <div className="flex items-center gap-2 text-xs font-medium text-foreground">
                <Badge variant="default" className="tabular-nums">
                  {selectedRows.length}
                </Badge>
                <span>
                  user{selectedRows.length === 1 ? "" : "s"} selected on this
                  page
                </span>
              </div>

              <div className="flex flex-wrap items-center gap-1.5">
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  className="h-8 rounded-xl"
                  disabled={isMutationPending}
                  onClick={() =>
                    setPendingAction({
                      type: "bulk-status",
                      users: selectedRows,
                      nextEnabled: true,
                    })
                  }
                >
                  <UserCheckIcon />
                  Enable
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  className="h-8 rounded-xl"
                  disabled={isMutationPending}
                  onClick={() =>
                    setPendingAction({
                      type: "bulk-status",
                      users: selectedRows,
                      nextEnabled: false,
                    })
                  }
                >
                  <UserXIcon />
                  Disable
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="destructive"
                  className="h-8 rounded-xl"
                  disabled={isMutationPending}
                  onClick={() =>
                    setPendingAction({
                      type: "bulk-delete",
                      users: selectedRows,
                    })
                  }
                >
                  <Trash2Icon />
                  Delete
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  className="h-8 rounded-xl text-muted-foreground"
                  disabled={isMutationPending}
                  onClick={() => setRowSelection({})}
                >
                  <XIcon />
                  Clear
                </Button>
              </div>
            </div>
          )}

          <table.Content
            emptyIcon={<UsersIcon />}
            emptyTitle="No matching users"
            emptyDescription="Try clearing your search query or adjusting the active filters."
            onRowClick={(row) => setSelectedUserId(row.id)}
          />

          <table.Pagination />
        </TableBase>
      </table.AppTable>

      <UserDetailDialog
        user={selectedUser}
        currentUserId={currentUser?.id}
        onOpenChange={(open) => {
          if (!open) {
            setSelectedUserId(null)
          }
        }}
        onRequestAction={setPendingAction}
        onEditUser={(target) => {
          setSelectedUserId(null)
          setEditingUser(target)
        }}
      />

      <CreateUserDialog
        open={createDialogOpen}
        onOpenChange={setCreateDialogOpen}
      />

      <EditUserDialog
        user={editingUser}
        currentUserId={currentUser?.id}
        onOpenChange={(open) => {
          if (!open) {
            setEditingUser(null)
          }
        }}
      />

      <UserActionDialog
        action={pendingAction}
        isPending={isMutationPending}
        onOpenChange={(open) => {
          if (!open && !isMutationPending) {
            setPendingAction(null)
          }
        }}
        onConfirm={handleConfirmAction}
      />
    </div>
  )
}
