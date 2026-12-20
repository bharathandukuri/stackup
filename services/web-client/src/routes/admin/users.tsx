import { useCallback, useEffect, useMemo, useState } from "react"
import { createFileRoute } from "@tanstack/react-router"
import type {
  ColumnFiltersState,
  PaginationState,
  SortingState,
} from "@tanstack/react-table"
import {
  CheckCircle2Icon,
  CheckIcon,
  ClockIcon,
  EyeIcon,
  PencilIcon,
  RefreshCwIcon,
  ShieldCheckIcon,
  Trash2Icon,
  UserCheckIcon,
  UserCogIcon,
  UserPlusIcon,
  UserXIcon,
  UsersIcon,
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
  useAppTable,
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
  useDeleteUserMutation,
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

export const Route = createFileRoute("/admin/users")({
  component: AdminUsersPage,
})

const ALL_ROLES: readonly Role[] = ["CANDIDATE", "CREATOR", "ADMIN"]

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

const QUICK_FILTER_COLUMNS: Record<UserQuickFilterKey, ColumnFiltersState> = {
  all: [],
  active: [{ id: "enabled", value: ["true"] }],
  pending: [{ id: "emailVerified", value: ["false"] }],
  privileged: [{ id: "role", value: ["ADMIN", "CREATOR"] }],
}

const userColumnHelper = createAppColumnHelper<User>()

function extractFilterValues(
  filters: ColumnFiltersState,
  columnId: string,
): string[] {
  const entry = filters.find((item) => item.id === columnId)
  return Array.isArray(entry?.value) ? entry.value.map(String) : []
}

function AdminUsersPage() {
  const { user: currentUser } = useAuth()

  const [pagination, setPagination] = useState<PaginationState>({
    pageIndex: 0,
    pageSize: 10,
  })
  const [sorting, setSorting] = useState<SortingState>([
    { id: "createdAt", desc: true },
  ])
  const [columnFilters, setColumnFilters] = useState<ColumnFiltersState>([])
  const [globalFilter, setGlobalFilter] = useState("")
  const [debouncedSearch, setDebouncedSearch] = useState("")

  useEffect(() => {
    const trimmed = globalFilter.trim()
    const timer = window.setTimeout(
      () => {
        setDebouncedSearch(trimmed)
      },
      trimmed.length === 0 ? 0 : 300,
    )
    return () => window.clearTimeout(timer)
  }, [globalFilter])

  const isSearchSettled = globalFilter.trim() === debouncedSearch

  const roleFilterValues = useMemo(
    () => extractFilterValues(columnFilters, "role") as Role[],
    [columnFilters],
  )
  const enabledFilterValues = useMemo(
    () => extractFilterValues(columnFilters, "enabled"),
    [columnFilters],
  )
  const verifiedFilterValues = useMemo(
    () => extractFilterValues(columnFilters, "emailVerified"),
    [columnFilters],
  )

  const activeSort = sorting[0]
  const usersQuery = useUsersQuery(
    {
      page: pagination.pageIndex,
      size: pagination.pageSize,
      search: debouncedSearch || undefined,
      roles: roleFilterValues.length > 0 ? roleFilterValues : undefined,
      enabled:
        enabledFilterValues.length === 1
          ? enabledFilterValues[0] === "true"
          : undefined,
      emailVerified:
        verifiedFilterValues.length === 1
          ? verifiedFilterValues[0] === "true"
          : undefined,
      sortBy: activeSort?.id ?? "createdAt",
      sortDir: activeSort ? (activeSort.desc ? "desc" : "asc") : "desc",
    },
    isSearchSettled,
  )

  const updateRoleMutation = useUpdateUserRoleMutation()
  const updateStatusMutation = useUpdateUserStatusMutation()
  const deleteUserMutation = useDeleteUserMutation()

  const [pendingAction, setPendingAction] = useState<PendingUserAction | null>(
    null,
  )
  const [selectedUserId, setSelectedUserId] = useState<string | null>(null)
  const [editingUser, setEditingUser] = useState<User | null>(null)
  const [createDialogOpen, setCreateDialogOpen] = useState(false)

  const usersPage = usersQuery.data
  const users = usersPage?.content ?? EMPTY_TABLE_DATA

  const selectedUser = useMemo(
    () => users.find((candidate) => candidate.id === selectedUserId) ?? null,
    [users, selectedUserId],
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

  const tableOptions = useMemo(
    () => ({
      data: users,
      columns,
      getRowId: (row: User) => row.id,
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
      },
      onPaginationChange: setPagination,
      onSortingChange: (updater: SortingState | ((prev: SortingState) => SortingState)) => {
        setSorting(updater)
        setPagination((prev) => ({ ...prev, pageIndex: 0 }))
      },
      onColumnFiltersChange: setColumnFilters,
      onGlobalFilterChange: setGlobalFilter,
    }),
    [
      users,
      columns,
      usersPage?.totalElements,
      usersPage?.totalPages,
      pagination,
      sorting,
      columnFilters,
      globalFilter,
    ],
  )

  const table = useAppTable(tableOptions)

  const quickFilter: UserQuickFilterKey = useMemo(() => {
    if (columnFilters.length === 0) {
      return "all"
    }
    if (columnFilters.length === 1) {
      const only = columnFilters[0]
      const values = Array.isArray(only.value) ? only.value : []
      if (only.id === "enabled" && values.length === 1 && values[0] === "true") {
        return "active"
      }
      if (
        only.id === "emailVerified" &&
        values.length === 1 &&
        values[0] === "false"
      ) {
        return "pending"
      }
      if (
        only.id === "role" &&
        values.length === 2 &&
        values.includes("ADMIN") &&
        values.includes("CREATOR")
      ) {
        return "privileged"
      }
    }
    return "all"
  }, [columnFilters])

  const handleSelectQuickFilter = useCallback((nextKey: UserQuickFilterKey) => {
    setColumnFilters(QUICK_FILTER_COLUMNS[nextKey])
    setPagination((prev) => ({ ...prev, pageIndex: 0 }))
  }, [])

  const isMutationPending =
    updateRoleMutation.isPending ||
    updateStatusMutation.isPending ||
    deleteUserMutation.isPending

  const handleConfirmAction = async () => {
    if (!pendingAction) {
      return
    }

    try {
      if (pendingAction.type === "delete") {
        await deleteUserMutation.mutateAsync(pendingAction.user.id)
        if (selectedUserId === pendingAction.user.id) {
          setSelectedUserId(null)
        }
        if (users.length === 1 && pagination.pageIndex > 0) {
          setPagination((prev) => ({
            ...prev,
            pageIndex: Math.max(prev.pageIndex - 1, 0),
          }))
        }
        notify.success("User deleted", {
          description: `${pendingAction.user.fullName} has been permanently removed.`,
        })
      } else if (pendingAction.type === "role") {
        const updated = await updateRoleMutation.mutateAsync({
          userId: pendingAction.user.id,
          role: pendingAction.nextRole,
        })
        notify.success("Role updated", {
          description: `${updated.fullName} is now ${updated.role}.`,
        })
      } else {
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
