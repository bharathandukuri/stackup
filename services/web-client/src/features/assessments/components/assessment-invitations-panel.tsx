import { useEffect, useMemo, useState } from "react"
import {
  AlertCircleIcon,
  AlertTriangleIcon,
  BanIcon,
  CheckCircle2Icon,
  ChevronLeftIcon,
  ChevronRightIcon,
  ClockIcon,
  MailIcon,
  MailPlusIcon,
  MailQuestionIcon,
  MailWarningIcon,
  RefreshCwIcon,
  RotateCcwIcon,
  SearchIcon,
  SendIcon,
  UserCheckIcon,
  XIcon,
} from "lucide-react"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogMedia,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Skeleton } from "@/components/ui/skeleton"
import { Spinner } from "@/components/ui/spinner"
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table"
import { Textarea } from "@/components/ui/textarea"
import {
  DEFAULT_INVITATION_POLL_MS,
  useAssessmentInvitationsQuery,
  useInviteCandidatesMutation,
  useResendAllUnsentMutation,
  useResendInvitationMutation,
  useRevokeInvitationMutation,
} from "@/features/assessments/hooks/use-assessment-invitations"
import type { AssessmentStatus } from "@/features/assessments/types/assessment"
import type {
  AssessmentInvitationItem,
  BatchInviteResponse,
  InvitationActiveFilter,
  InvitationDeliveryStatus,
} from "@/features/assessments/types/invitation"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import {
  MAX_INVITE_BATCH_SIZE,
  parseInviteEmailInput,
} from "@/features/assessments/utils/invitation-emails"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const ALL_VALUE = "__ALL__"
const DEFAULT_PAGE_SIZE = 20

const STATUS_LABELS: Record<InvitationActiveFilter, string> = {
  ALL: "All invitations",
  ACTIVE: "Active only",
  REVOKED: "Revoked only",
}

const DELIVERY_LABELS: Record<InvitationDeliveryStatus, string> = {
  PENDING: "Pending",
  SENT: "Sent",
  FAILED: "Failed",
  NOT_SENT: "Not sent",
}

export interface AssessmentInvitationsPanelProps {
  assessmentId: string
  assessmentStatus: AssessmentStatus
  pollIntervalMs?: number
}

function DeliveryStatusBadge({
  status,
}: {
  status: InvitationDeliveryStatus
}) {
  switch (status) {
    case "SENT":
      return (
        <Badge
          variant="default"
          className="gap-1 bg-emerald-600 text-white hover:bg-emerald-600"
        >
          <CheckCircle2Icon className="size-3" />
          Sent
        </Badge>
      )
    case "PENDING":
      return (
        <Badge variant="secondary" className="gap-1">
          <ClockIcon className="size-3" />
          Pending
        </Badge>
      )
    case "NOT_SENT":
      return (
        <Badge
          variant="outline"
          className="gap-1 border-amber-500/50 text-amber-700 dark:text-amber-300"
        >
          <MailQuestionIcon className="size-3" />
          Not sent
        </Badge>
      )
    case "FAILED":
      return (
        <Badge variant="destructive" className="gap-1">
          <MailWarningIcon className="size-3" />
          Failed
        </Badge>
      )
  }
}

export function AssessmentInvitationsPanel({
  assessmentId,
  assessmentStatus,
  pollIntervalMs = DEFAULT_INVITATION_POLL_MS,
}: AssessmentInvitationsPanelProps) {
  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])
  const isPublished = assessmentStatus === "PUBLISHED"
  const isReadOnly = !isPublished

  const [page, setPage] = useState(0)
  const [statusFilter, setStatusFilter] =
    useState<InvitationActiveFilter>("ALL")
  const [deliveryFilter, setDeliveryFilter] = useState<
    InvitationDeliveryStatus | undefined
  >(undefined)
  const [searchInput, setSearchInput] = useState("")
  const [debouncedSearch, setDebouncedSearch] = useState("")

  const [inviteDialogOpen, setInviteDialogOpen] = useState(false)
  const [rawEmailInput, setRawEmailInput] = useState("")
  const [inviteDialogError, setInviteDialogError] = useState<string | null>(
    null,
  )
  const [lastBatchResult, setLastBatchResult] =
    useState<BatchInviteResponse | null>(null)

  const [confirmResendUnsentOpen, setConfirmResendUnsentOpen] = useState(false)
  const [resendUnsentError, setResendUnsentError] = useState<string | null>(
    null,
  )

  const [pendingRevoke, setPendingRevoke] =
    useState<AssessmentInvitationItem | null>(null)
  const [revokeError, setRevokeError] = useState<string | null>(null)
  const [actionBannerError, setActionBannerError] = useState<string | null>(
    null,
  )

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedSearch(searchInput.trim())
      setPage(0)
    }, 250)
    return () => window.clearTimeout(timer)
  }, [searchInput])

  const invitationsQuery = useAssessmentInvitationsQuery(
    assessmentId,
    {
      page,
      size: DEFAULT_PAGE_SIZE,
      status: statusFilter,
      deliveryStatus: deliveryFilter,
      search: debouncedSearch || undefined,
    },
    {
      isPublished,
      pollIntervalMs,
    },
  )

  const inviteMutation = useInviteCandidatesMutation(assessmentId)
  const resendMutation = useResendInvitationMutation(assessmentId)
  const resendAllUnsentMutation = useResendAllUnsentMutation(assessmentId)
  const revokeMutation = useRevokeInvitationMutation(assessmentId)

  const parsedEmails = useMemo(
    () => parseInviteEmailInput(rawEmailInput),
    [rawEmailInput],
  )

  const data = invitationsQuery.data
  const pendingCount = data?.pendingCount ?? 0
  const sentCount = data?.sentCount ?? 0
  const failedCount = data?.failedCount ?? 0
  const notSentCount = data?.notSentCount ?? 0
  const activeCount = data?.activeCount ?? 0
  const revokedCount = data?.revokedCount ?? 0
  const unsentTotal = failedCount + notSentCount

  const handleSubmitInvite = async () => {
    setInviteDialogError(null)
    if (parsedEmails.invalidEmails.length > 0) {
      setInviteDialogError(
        `Invalid email address${parsedEmails.invalidEmails.length === 1 ? "" : "es"}: ${parsedEmails.invalidEmails.slice(0, 5).join(", ")}${parsedEmails.invalidEmails.length > 5 ? "…" : ""}`,
      )
      return
    }
    if (parsedEmails.validEmails.length === 0) {
      setInviteDialogError("Enter at least one valid email address.")
      return
    }
    if (parsedEmails.validEmails.length > MAX_INVITE_BATCH_SIZE) {
      setInviteDialogError(
        `You can invite at most ${MAX_INVITE_BATCH_SIZE} emails at once.`,
      )
      return
    }

    try {
      const result = await inviteMutation.mutateAsync({
        emails: parsedEmails.validEmails,
      })
      setLastBatchResult(result)
      setInviteDialogOpen(false)
      setRawEmailInput("")
      setPage(0)

      const queued = result.invitedCount + result.reactivatedCount
      if (queued > 0) {
        notify.success("Invitations queued", {
          description: `${queued} invitation email${queued === 1 ? "" : "s"} queued for delivery.`,
        })
      } else if (result.rejectedCount > 0) {
        notify.info("No new invitations queued", {
          description: `${result.rejectedCount} email${result.rejectedCount === 1 ? "" : "s"} rejected.`,
        })
      } else {
        notify.info("No new invitations queued", {
          description: "All entered emails are already invited.",
        })
      }
    } catch (error) {
      const parsed = parseApiError(error)
      const message =
        parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
        parsed.status === 429
          ? formatRateLimitMessage(parsed)
          : parsed.message
      setInviteDialogError(message)
      notify.error("Failed to invite candidates", { description: message })
    }
  }

  const handleResendSingle = async (item: AssessmentInvitationItem) => {
    setActionBannerError(null)
    try {
      await resendMutation.mutateAsync(item.id)
      notify.success("Resend queued", {
        description: `Queued invitation email for ${item.email}.`,
      })
    } catch (error) {
      const parsed = parseApiError(error)
      const message =
        parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
        parsed.status === 429
          ? formatRateLimitMessage(parsed)
          : parsed.message
      setActionBannerError(message)
      notify.error("Unable to resend invitation", { description: message })
    }
  }

  const handleConfirmResendUnsent = async () => {
    setResendUnsentError(null)
    try {
      const result = await resendAllUnsentMutation.mutateAsync()
      setConfirmResendUnsentOpen(false)
      notify.success("Unsent invitations queued", {
        description:
          result.queuedCount > 0
            ? `Queued ${result.queuedCount} email${result.queuedCount === 1 ? "" : "s"}.`
            : "All unsent invitations are already pending delivery.",
      })
    } catch (error) {
      const parsed = parseApiError(error)
      const message =
        parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
        parsed.status === 429
          ? formatRateLimitMessage(parsed)
          : parsed.message
      setResendUnsentError(message)
      notify.error("Unable to resend unsent invitations", {
        description: message,
      })
    }
  }

  const handleConfirmRevoke = async () => {
    if (!pendingRevoke) {
      return
    }
    setRevokeError(null)
    setActionBannerError(null)
    try {
      await revokeMutation.mutateAsync(pendingRevoke.id)
      notify.success("Invitation revoked", {
        description: `Revoked access for ${pendingRevoke.email}.`,
      })
      setPendingRevoke(null)
    } catch (error) {
      const parsed = parseApiError(error)
      const message =
        parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
        parsed.status === 429
          ? formatRateLimitMessage(parsed)
          : parsed.message
      setRevokeError(message)
      setActionBannerError(message)
      notify.error("Unable to revoke invitation", { description: message })
    }
  }

  const hasFilters =
    statusFilter !== "ALL" ||
    Boolean(deliveryFilter) ||
    searchInput.trim().length > 0

  return (
    <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
      <CardHeader className="gap-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <CardTitle className="text-base">Candidate Invitations</CardTitle>
              {isReadOnly && (
                <Badge variant="secondary" className="text-xs">
                  Read-only
                </Badge>
              )}
              {isPublished && pendingCount > 0 && (
                <Badge
                  variant="outline"
                  className="gap-1.5 border-primary/40 text-xs text-primary"
                >
                  <Spinner className="size-3" />
                  Refreshing pending ({pendingCount})
                </Badge>
              )}
            </div>
            <CardDescription>
              {isPublished
                ? "Invite candidates by email, monitor outbox delivery, resend unsent links, or revoke access before an attempt starts."
                : "Archived invitation audit log. Invitations, resends, and revocations are disabled."}
            </CardDescription>
          </div>

          {!isReadOnly && (
            <div className="flex flex-wrap items-center gap-2">
              <Button
                type="button"
                variant="outline"
                size="sm"
                className="gap-1.5 rounded-xl"
                disabled={
                  unsentTotal === 0 || resendAllUnsentMutation.isPending
                }
                onClick={() => {
                  setResendUnsentError(null)
                  setConfirmResendUnsentOpen(true)
                }}
              >
                <RotateCcwIcon className="size-3.5" />
                Resend all unsent ({unsentTotal})
              </Button>
              <Button
                type="button"
                size="sm"
                className="gap-1.5 rounded-xl"
                onClick={() => {
                  setInviteDialogError(null)
                  setInviteDialogOpen(true)
                }}
              >
                <MailPlusIcon className="size-3.5" />
                Invite candidates
              </Button>
            </div>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs">
          <Badge variant="outline" className="font-normal tabular-nums">
            Active: {activeCount}
          </Badge>
          <Badge variant="outline" className="font-normal tabular-nums">
            Revoked: {revokedCount}
          </Badge>
          <Badge variant="secondary" className="gap-1 tabular-nums">
            <ClockIcon className="size-3" />
            Pending: {pendingCount}
          </Badge>
          <Badge
            variant="secondary"
            className="gap-1 bg-emerald-500/12 text-emerald-700 tabular-nums dark:text-emerald-300"
          >
            <CheckCircle2Icon className="size-3" />
            Sent: {sentCount}
          </Badge>
          <Badge
            variant="secondary"
            className="gap-1 bg-destructive/12 text-destructive tabular-nums"
          >
            <MailWarningIcon className="size-3" />
            Failed: {failedCount}
          </Badge>
          <Badge
            variant="secondary"
            className="gap-1 bg-amber-500/12 text-amber-700 tabular-nums dark:text-amber-300"
          >
            <MailQuestionIcon className="size-3" />
            Not sent: {notSentCount}
          </Badge>
        </div>
      </CardHeader>

      <CardContent className="space-y-4">
        {isPublished && unsentTotal > 0 && (
          <Alert className="rounded-2xl border-amber-500/40 bg-amber-500/8">
            <AlertTriangleIcon className="text-amber-600 dark:text-amber-400" />
            <AlertTitle>Unsent invitations pending resend</AlertTitle>
            <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
              <span>
                {notSentCount > 0 &&
                  `${notSentCount} not sent (including emails skipped during unpublish)`}
                {notSentCount > 0 && failedCount > 0 ? " and " : ""}
                {failedCount > 0 && `${failedCount} failed SMTP delivery`}
                . Resend unsent invitations so candidates receive their invite links.
              </span>
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg bg-background"
                onClick={() => {
                  setResendUnsentError(null)
                  setConfirmResendUnsentOpen(true)
                }}
              >
                <SendIcon className="size-3" />
                Resend all unsent
              </Button>
            </AlertDescription>
          </Alert>
        )}

        {lastBatchResult && (
          <Alert
            className={
              lastBatchResult.rejectedCount > 0
                ? "rounded-2xl border-amber-500/45 bg-amber-500/8"
                : "rounded-2xl border-primary/35 bg-primary/5"
            }
          >
            <MailIcon />
            <AlertTitle className="flex items-center justify-between gap-2">
              <span>Batch invitation summary</span>
              <Button
                type="button"
                variant="ghost"
                size="icon-xs"
                aria-label="Dismiss batch summary"
                onClick={() => setLastBatchResult(null)}
              >
                <XIcon className="size-3.5" />
              </Button>
            </AlertTitle>
            <AlertDescription className="space-y-2">
              <p>
                Invited: <strong>{lastBatchResult.invitedCount}</strong> ·
                Reactivated: <strong>{lastBatchResult.reactivatedCount}</strong>{" "}
                · Already invited:{" "}
                <strong>{lastBatchResult.alreadyInvitedCount}</strong> ·
                Rejected: <strong>{lastBatchResult.rejectedCount}</strong>
              </p>
              {lastBatchResult.rejected.length > 0 && (
                <ul className="list-disc space-y-1 pl-4 text-xs text-foreground">
                  {lastBatchResult.rejected.map((item) => (
                    <li key={item.email}>
                      <span className="font-mono">{item.email}</span> —{" "}
                      {item.reason}
                    </li>
                  ))}
                </ul>
              )}
            </AlertDescription>
          </Alert>
        )}

        {actionBannerError && (
          <Alert variant="destructive" className="rounded-2xl">
            <AlertCircleIcon />
            <AlertDescription>{actionBannerError}</AlertDescription>
          </Alert>
        )}

        <div className="flex flex-wrap items-center gap-2.5">
          <div className="relative min-w-[220px] flex-1">
            <SearchIcon className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              type="search"
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
              placeholder="Search invited email or name..."
              aria-label="Search invitations"
              className="h-9 rounded-xl pl-9"
            />
          </div>

          <Select
            value={statusFilter}
            onValueChange={(value) => {
              if (value) {
                setStatusFilter(value as InvitationActiveFilter)
                setPage(0)
              }
            }}
          >
            <SelectTrigger
              aria-label="Filter by invitation status"
              className="h-9 w-44 rounded-xl"
            >
              <SelectValue>{STATUS_LABELS[statusFilter]}</SelectValue>
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All invitations</SelectItem>
              <SelectItem value="ACTIVE">Active only</SelectItem>
              <SelectItem value="REVOKED">Revoked only</SelectItem>
            </SelectContent>
          </Select>

          <Select
            value={deliveryFilter ?? ALL_VALUE}
            onValueChange={(value) => {
              setDeliveryFilter(
                !value || value === ALL_VALUE
                  ? undefined
                  : (value as InvitationDeliveryStatus),
              )
              setPage(0)
            }}
          >
            <SelectTrigger
              aria-label="Filter by delivery status"
              className="h-9 w-44 rounded-xl"
            >
              <SelectValue>
                {deliveryFilter
                  ? DELIVERY_LABELS[deliveryFilter]
                  : "All deliveries"}
              </SelectValue>
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_VALUE}>All deliveries</SelectItem>
              <SelectItem value="PENDING">Pending</SelectItem>
              <SelectItem value="SENT">Sent</SelectItem>
              <SelectItem value="FAILED">Failed</SelectItem>
              <SelectItem value="NOT_SENT">Not sent</SelectItem>
            </SelectContent>
          </Select>

          {hasFilters && (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              className="h-9 rounded-xl"
              onClick={() => {
                setSearchInput("")
                setDebouncedSearch("")
                setStatusFilter("ALL")
                setDeliveryFilter(undefined)
                setPage(0)
              }}
            >
              Reset
            </Button>
          )}
        </div>

        {invitationsQuery.isLoading ? (
          <div className="space-y-2.5 py-2">
            <Skeleton className="h-10 w-full rounded-xl" />
            <Skeleton className="h-10 w-full rounded-xl" />
            <Skeleton className="h-10 w-full rounded-xl" />
          </div>
        ) : invitationsQuery.isError ? (
          <Alert variant="destructive" className="rounded-2xl">
            <AlertCircleIcon />
            <AlertTitle>Unable to load invitations</AlertTitle>
            <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
              <span>{parseApiError(invitationsQuery.error).message}</span>
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg bg-background text-foreground"
                onClick={() => void invitationsQuery.refetch()}
              >
                <RefreshCwIcon className="size-3" />
                Retry
              </Button>
            </AlertDescription>
          </Alert>
        ) : !data || data.items.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-border/80 bg-muted/20 px-6 py-10 text-center">
            <p className="text-sm font-medium text-foreground">
              {hasFilters
                ? "No invitations match your current filters."
                : "No candidates invited yet."}
            </p>
            <p className="mt-1 text-xs text-muted-foreground">
              {hasFilters
                ? "Try clearing search or filter criteria."
                : isPublished
                  ? "Click Invite candidates above to add emails in bulk."
                  : "No invitations were recorded before this assessment was archived."}
            </p>
          </div>
        ) : (
          <div className="overflow-x-auto rounded-2xl border border-border/70">
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>Candidate</TableHead>
                  <TableHead>Access</TableHead>
                  <TableHead>Delivery</TableHead>
                  <TableHead>Last sent ({browserTimeZone})</TableHead>
                  {!isReadOnly && (
                    <TableHead className="text-right">Actions</TableHead>
                  )}
                </TableRow>
              </TableHeader>
              <TableBody>
                {data.items.map((item) => (
                  <TableRow key={item.id}>
                    <TableCell className="align-top">
                      <div className="space-y-0.5">
                        <p className="font-medium text-foreground">
                          {item.email}
                        </p>
                        <div className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
                          {item.userFullName ? (
                            <span>{item.userFullName}</span>
                          ) : (
                            <span>Not yet registered</span>
                          )}
                          {item.userId && (
                            <Badge
                              variant="outline"
                              className="h-4 gap-1 px-1.5 text-[10px]"
                            >
                              <UserCheckIcon className="size-2.5" />
                              {item.userEmailVerified
                                ? "Verified"
                                : "Unverified"}
                            </Badge>
                          )}
                        </div>
                      </div>
                    </TableCell>
                    <TableCell className="align-top">
                      {item.revoked ? (
                        <div className="space-y-0.5">
                          <Badge variant="outline" className="gap-1">
                            <BanIcon className="size-3" />
                            Revoked
                          </Badge>
                          {item.revokedAt && (
                            <p className="text-[11px] text-muted-foreground">
                              {formatInTimeZone(
                                item.revokedAt,
                                browserTimeZone,
                              )}
                            </p>
                          )}
                        </div>
                      ) : (
                        <div className="space-y-0.5">
                          <Badge variant="secondary">Active</Badge>
                          <p className="text-[11px] text-muted-foreground">
                            Invited{" "}
                            {formatInTimeZone(item.invitedAt, browserTimeZone)}
                          </p>
                        </div>
                      )}
                    </TableCell>
                    <TableCell className="max-w-xs align-top">
                      <div className="space-y-1">
                        <DeliveryStatusBadge status={item.deliveryStatus} />
                        {item.lastDeliveryError && (
                          <p className="text-xs break-words text-muted-foreground">
                            {item.lastDeliveryError}
                          </p>
                        )}
                      </div>
                    </TableCell>
                    <TableCell className="align-top text-xs text-muted-foreground">
                      {item.lastSentAt
                        ? formatInTimeZone(item.lastSentAt, browserTimeZone)
                        : "Never"}
                    </TableCell>
                    {!isReadOnly && (
                      <TableCell className="text-right align-top">
                        {!item.revoked ? (
                          <div className="flex justify-end gap-1.5">
                            <Button
                              type="button"
                              variant="outline"
                              size="xs"
                              className="gap-1 rounded-lg"
                              disabled={resendMutation.isPending}
                              aria-label={`Resend invitation to ${item.email}`}
                              onClick={() => void handleResendSingle(item)}
                            >
                              <SendIcon className="size-3" />
                              Resend
                            </Button>
                            <Button
                              type="button"
                              variant="ghost"
                              size="xs"
                              className="gap-1 rounded-lg text-destructive hover:text-destructive"
                              disabled={!item.canRevoke || revokeMutation.isPending}
                              aria-label={`Revoke invitation for ${item.email}`}
                              onClick={() => {
                                setRevokeError(null)
                                setPendingRevoke(item)
                              }}
                            >
                              <BanIcon className="size-3" />
                              Revoke
                            </Button>
                          </div>
                        ) : (
                          <span className="text-xs text-muted-foreground">
                            —
                          </span>
                        )}
                      </TableCell>
                    )}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </div>
        )}

        {data && data.totalPages > 1 && (
          <div className="flex items-center justify-between gap-3 pt-1 text-xs text-muted-foreground">
            <span>
              Page {data.page + 1} of {data.totalPages} · {data.totalElements}{" "}
              total
            </span>
            <div className="flex items-center gap-1.5">
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg"
                disabled={!data.hasPrevious}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
              >
                <ChevronLeftIcon className="size-3.5" />
                Previous
              </Button>
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg"
                disabled={!data.hasNext}
                onClick={() => setPage((p) => p + 1)}
              >
                Next
                <ChevronRightIcon className="size-3.5" />
              </Button>
            </div>
          </div>
        )}
      </CardContent>

      {/* Invite Candidates Dialog */}
      <Dialog
        open={inviteDialogOpen}
        onOpenChange={(open) => {
          if (!inviteMutation.isPending) {
            setInviteDialogError(null)
            setInviteDialogOpen(open)
          }
        }}
      >
        <DialogContent className="sm:max-w-lg">
          <DialogHeader>
            <DialogTitle>Invite candidates</DialogTitle>
            <DialogDescription>
              Add or paste candidate email addresses separated by commas, spaces,
              or new lines (up to {MAX_INVITE_BATCH_SIZE} per batch).
            </DialogDescription>
          </DialogHeader>

          <div className="space-y-3">
            <Textarea
              value={rawEmailInput}
              onChange={(event) => {
                setRawEmailInput(event.target.value)
                setInviteDialogError(null)
              }}
              placeholder={
                "alice@example.com\nbob@example.com, carol@example.com"
              }
              aria-label="Candidate emails"
              rows={6}
              className="rounded-xl font-mono text-xs"
            />

            <div className="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
              <span>
                {parsedEmails.validEmails.length} valid unique email
                {parsedEmails.validEmails.length === 1 ? "" : "s"}
                {parsedEmails.duplicateCount > 0 &&
                  ` (${parsedEmails.duplicateCount} duplicate${parsedEmails.duplicateCount === 1 ? "" : "s"} removed)`}
              </span>
              {parsedEmails.invalidEmails.length > 0 && (
                <span className="text-destructive">
                  {parsedEmails.invalidEmails.length} invalid
                </span>
              )}
            </div>

            {inviteDialogError && (
              <Alert variant="destructive" className="rounded-xl">
                <AlertCircleIcon />
                <AlertDescription>{inviteDialogError}</AlertDescription>
              </Alert>
            )}
          </div>

          <DialogFooter>
            <Button
              type="button"
              variant="outline"
              disabled={inviteMutation.isPending}
              onClick={() => setInviteDialogOpen(false)}
            >
              Cancel
            </Button>
            <Button
              type="button"
              disabled={inviteMutation.isPending}
              onClick={() => void handleSubmitInvite()}
            >
              {inviteMutation.isPending ? (
                <>
                  <Spinner />
                  Sending invites...
                </>
              ) : (
                <>
                  <MailPlusIcon className="size-4" />
                  Send invitations
                </>
              )}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* Resend All Unsent Confirmation Dialog */}
      <AlertDialog
        open={confirmResendUnsentOpen}
        onOpenChange={(open) => {
          if (!resendAllUnsentMutation.isPending) {
            setResendUnsentError(null)
            setConfirmResendUnsentOpen(open)
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogMedia className="bg-primary/10 text-primary">
              <RotateCcwIcon />
            </AlertDialogMedia>
            <AlertDialogTitle>Resend all unsent invitations?</AlertDialogTitle>
            <AlertDialogDescription>
              This will queue {unsentTotal} unsent active invitation
              {unsentTotal === 1 ? "" : "s"} ({notSentCount} not sent,{" "}
              {failedCount} failed) for delivery. Invitations that are already
              pending or sent will not be duplicated.
            </AlertDialogDescription>
          </AlertDialogHeader>

          {resendUnsentError && (
            <Alert variant="destructive" className="rounded-xl">
              <AlertCircleIcon />
              <AlertDescription>{resendUnsentError}</AlertDescription>
            </Alert>
          )}

          <AlertDialogFooter>
            <AlertDialogCancel disabled={resendAllUnsentMutation.isPending}>
              Cancel
            </AlertDialogCancel>
            <AlertDialogAction
              disabled={resendAllUnsentMutation.isPending}
              onClick={(event) => {
                event.preventDefault()
                void handleConfirmResendUnsent()
              }}
            >
              {resendAllUnsentMutation.isPending ? (
                <>
                  <Spinner />
                  Queueing...
                </>
              ) : (
                "Confirm resend"
              )}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      {/* Revoke Invitation Confirmation Dialog */}
      <AlertDialog
        open={pendingRevoke !== null}
        onOpenChange={(open) => {
          if (!open && !revokeMutation.isPending) {
            setRevokeError(null)
            setPendingRevoke(null)
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogMedia className="bg-destructive/10 text-destructive">
              <BanIcon />
            </AlertDialogMedia>
            <AlertDialogTitle>Revoke candidate invitation?</AlertDialogTitle>
            <AlertDialogDescription>
              {pendingRevoke
                ? `Revokes assessment access for ${pendingRevoke.email} and cancels any queued email. Revocation is blocked once a candidate starts an attempt.`
                : ""}
            </AlertDialogDescription>
          </AlertDialogHeader>

          {revokeError && (
            <Alert variant="destructive" className="rounded-xl">
              <AlertCircleIcon />
              <AlertDescription>{revokeError}</AlertDescription>
            </Alert>
          )}

          <AlertDialogFooter>
            <AlertDialogCancel disabled={revokeMutation.isPending}>
              Cancel
            </AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              disabled={revokeMutation.isPending}
              onClick={(event) => {
                event.preventDefault()
                void handleConfirmRevoke()
              }}
            >
              {revokeMutation.isPending ? (
                <>
                  <Spinner />
                  Revoking...
                </>
              ) : (
                "Revoke invitation"
              )}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </Card>
  )
}
