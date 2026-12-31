import { useMemo, useState } from "react"
import {
  AlertCircleIcon,
  CheckCircle2Icon,
  DownloadIcon,
  EyeIcon,
  Loader2Icon,
  OctagonXIcon,
  RotateCcwIcon,
  SearchIcon,
  UserXIcon,
  XCircleIcon,
} from "lucide-react"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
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
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Skeleton } from "@/components/ui/skeleton"
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table"
import { Textarea } from "@/components/ui/textarea"
import { exportAssessmentAttemptsCsvApi } from "@/features/assessments/api/assessment-attempts-api"
import {
  useAdminAttemptDetailQuery,
  useAssessmentAttemptsQuery,
  useRemoveCandidateAttemptMutation,
  useResetCandidateAttemptMutation,
  useStopAssessmentMutation,
} from "@/features/assessments/hooks/use-assessment-attempts"
import type {
  AdminAttemptFilterStatus,
  AdminAttemptSummary,
} from "@/features/assessments/types/admin-attempt"
import type { AssessmentDetail } from "@/features/assessments/types/assessment"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import { parseApiError } from "@/lib/api-error"
import { notify } from "@/lib/notify"
import { cn } from "@/lib/utils"

const PAGE_SIZE = 20

const STATUS_LABELS: Record<AdminAttemptFilterStatus, string> = {
  NOT_STARTED: "Not started",
  IN_PROGRESS: "In progress",
  SUBMITTED: "Submitted",
  EXPIRED: "Expired",
  STOPPED: "Stopped",
  TERMINATED: "Terminated",
  RESET: "Reset",
}

function getStatusBadgeVariant(
  status: AdminAttemptFilterStatus,
): "default" | "secondary" | "outline" | "destructive" {
  switch (status) {
    case "IN_PROGRESS":
      return "default"
    case "SUBMITTED":
      return "secondary"
    case "TERMINATED":
    case "STOPPED":
      return "destructive"
    default:
      return "outline"
  }
}

export function AssessmentAttemptsPanel({
  assessment,
}: {
  assessment: AssessmentDetail
}) {
  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])
  const [page, setPage] = useState(0)
  const [statusFilter, setStatusFilter] = useState<
    AdminAttemptFilterStatus | "ALL"
  >("ALL")
  const [searchInput, setSearchInput] = useState("")
  const [viewingAttemptId, setViewingAttemptId] = useState<string | null>(null)
  const [stopDialogOpen, setStopDialogOpen] = useState(false)
  const [removeTarget, setRemoveTarget] = useState<AdminAttemptSummary | null>(
    null,
  )
  const [removeReason, setRemoveReason] = useState("")
  const [resetTarget, setResetTarget] = useState<AdminAttemptSummary | null>(
    null,
  )
  const [isExporting, setIsExporting] = useState(false)

  const attemptsQuery = useAssessmentAttemptsQuery(assessment.id, {
    page,
    size: PAGE_SIZE,
    status: statusFilter,
    search: searchInput,
  })
  const detailQuery = useAdminAttemptDetailQuery(
    assessment.id,
    viewingAttemptId,
  )

  const stopMutation = useStopAssessmentMutation(assessment.id)
  const removeMutation = useRemoveCandidateAttemptMutation(assessment.id)
  const resetMutation = useResetCandidateAttemptMutation(assessment.id)

  const isPublished = assessment.status === "PUBLISHED"
  const isStopped = Boolean(assessment.stoppedAt)
  const isWindowEnded = assessment.windowState === "ENDED"

  const canStop = isPublished && !isStopped
  const canMutateAttempts = isPublished && !isStopped

  const handleStopConfirm = async () => {
    try {
      const result = await stopMutation.mutateAsync(assessment.lockVersion)
      notify.success("Assessment stopped", {
        description: `Finalized ${result.stoppedAttemptCount} active attempt(s) and released results.`,
      })
      setStopDialogOpen(false)
    } catch (err) {
      notify.error("Failed to stop assessment", {
        description: parseApiError(err).message,
      })
    }
  }

  const handleRemoveConfirm = async () => {
    if (!removeTarget?.attemptId || removeReason.trim().length === 0) {
      return
    }
    try {
      await removeMutation.mutateAsync({
        attemptId: removeTarget.attemptId,
        reason: removeReason.trim(),
      })
      notify.success("Candidate removed", {
        description: `${removeTarget.candidateEmail} was terminated.`,
      })
      setRemoveTarget(null)
      setRemoveReason("")
    } catch (err) {
      notify.error("Failed to remove candidate", {
        description: parseApiError(err).message,
      })
    }
  }

  const handleResetConfirm = async () => {
    if (!resetTarget?.attemptId) {
      return
    }
    try {
      await resetMutation.mutateAsync(resetTarget.attemptId)
      notify.success("Attempt reset", {
        description: `${resetTarget.candidateEmail} can now start a fresh attempt.`,
      })
      setResetTarget(null)
    } catch (err) {
      notify.error("Failed to reset attempt", {
        description: parseApiError(err).message,
      })
    }
  }

  const handleExportCsv = async () => {
    setIsExporting(true)
    try {
      const blob = await exportAssessmentAttemptsCsvApi(assessment.id, {
        status: statusFilter,
        search: searchInput,
      })
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement("a")
      anchor.href = url
      anchor.download = `assessment-${assessment.id}-attempts.csv`
      document.body.appendChild(anchor)
      anchor.click()
      anchor.remove()
      URL.revokeObjectURL(url)
    } catch (err) {
      notify.error("Failed to export CSV", {
        description: parseApiError(err).message,
      })
    } finally {
      setIsExporting(false)
    }
  }

  const data = attemptsQuery.data

  return (
    <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
      <CardHeader className="space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <CardTitle className="text-lg">Monitoring &amp; Results</CardTitle>
            <CardDescription>
              Track invited candidates, inspect answers, stop the assessment, or
              export results.
            </CardDescription>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="gap-1.5 rounded-xl"
              disabled={isExporting}
              onClick={() => void handleExportCsv()}
            >
              {isExporting ? (
                <Loader2Icon className="size-3.5 animate-spin" />
              ) : (
                <DownloadIcon className="size-3.5" />
              )}
              Export CSV
            </Button>
            {canStop && (
              <Button
                type="button"
                variant="destructive"
                size="sm"
                className="gap-1.5 rounded-xl"
                onClick={() => setStopDialogOpen(true)}
              >
                <OctagonXIcon className="size-3.5" />
                Stop Assessment
              </Button>
            )}
          </div>
        </div>

        {isStopped && assessment.stoppedAt && (
          <Alert className="rounded-xl border-destructive/40 bg-destructive/5">
            <OctagonXIcon className="text-destructive" />
            <AlertTitle>Assessment stopped</AlertTitle>
            <AlertDescription>
              Stopped at {formatInTimeZone(assessment.stoppedAt, browserTimeZone)}.
              Results are released and no new starts or saves are allowed.
            </AlertDescription>
          </Alert>
        )}

        {data && (
          <div className="flex flex-wrap gap-2 text-xs">
            <Badge variant="outline">Not started: {data.notStartedCount}</Badge>
            <Badge variant="default">In progress: {data.inProgressCount}</Badge>
            <Badge variant="secondary">Submitted: {data.submittedCount}</Badge>
            <Badge variant="outline">Expired: {data.expiredCount}</Badge>
            <Badge variant="outline">Stopped: {data.stoppedCount}</Badge>
            <Badge variant="destructive">
              Terminated: {data.terminatedCount}
            </Badge>
            <Badge variant="outline">Reset: {data.resetCount}</Badge>
          </div>
        )}
      </CardHeader>

      <CardContent className="space-y-4">
        <div className="flex flex-wrap items-center gap-3">
          <div className="relative min-w-[220px] flex-1">
            <SearchIcon className="pointer-events-none absolute top-1/2 left-3 size-3.5 -translate-y-1/2 text-muted-foreground" />
            <Input
              type="search"
              aria-label="Search candidates"
              value={searchInput}
              onChange={(e) => {
                setSearchInput(e.target.value)
                setPage(0)
              }}
              placeholder="Search by candidate email or name..."
              className="rounded-xl pl-8"
            />
          </div>
          <Select
            value={statusFilter}
            onValueChange={(value) => {
              setStatusFilter(value as AdminAttemptFilterStatus | "ALL")
              setPage(0)
            }}
          >
            <SelectTrigger className="w-44 rounded-xl" aria-label="Filter status">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">All statuses</SelectItem>
              {(Object.keys(STATUS_LABELS) as AdminAttemptFilterStatus[]).map(
                (key) => (
                  <SelectItem key={key} value={key}>
                    {STATUS_LABELS[key]}
                  </SelectItem>
                ),
              )}
            </SelectContent>
          </Select>
        </div>

        {attemptsQuery.isLoading ? (
          <Skeleton className="h-48 w-full rounded-xl" />
        ) : attemptsQuery.isError ? (
          <Alert variant="destructive" className="rounded-xl">
            <AlertCircleIcon />
            <AlertTitle>Unable to load attempts</AlertTitle>
            <AlertDescription>
              {parseApiError(attemptsQuery.error).message}
            </AlertDescription>
          </Alert>
        ) : !data || data.items.length === 0 ? (
          <p className="py-8 text-center text-sm text-muted-foreground">
            No candidates match the current filter.
          </p>
        ) : (
          <>
            <div className="overflow-x-auto rounded-xl border border-border/70">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>Candidate</TableHead>
                    <TableHead>Attempt</TableHead>
                    <TableHead>Status</TableHead>
                    <TableHead>Score</TableHead>
                    <TableHead>Started</TableHead>
                    <TableHead className="text-right">Actions</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {data.items.map((row) => {
                    const rowKey =
                      row.attemptId ?? `not-started-${row.candidateEmail}`
                    const canRemove =
                      canMutateAttempts &&
                      row.attemptId !== null &&
                      row.status === "IN_PROGRESS"
                    const canReset =
                      canMutateAttempts &&
                      row.attemptId !== null &&
                      row.status !== "RESET" &&
                      !isWindowEnded

                    return (
                      <TableRow key={rowKey}>
                        <TableCell>
                          <div className="space-y-0.5">
                            {row.candidateName && (
                              <p className="text-sm font-medium">
                                {row.candidateName}
                              </p>
                            )}
                            <p className="text-xs text-muted-foreground">
                              {row.candidateEmail}
                            </p>
                          </div>
                        </TableCell>
                        <TableCell className="tabular-nums">
                          {row.attemptNumber !== null
                            ? `#${row.attemptNumber}`
                            : "—"}
                        </TableCell>
                        <TableCell>
                          <Badge variant={getStatusBadgeVariant(row.status)}>
                            {STATUS_LABELS[row.status]}
                          </Badge>
                        </TableCell>
                        <TableCell className="tabular-nums">
                          {row.score !== null && row.maxScore !== null
                            ? `${row.score} / ${row.maxScore}`
                            : "—"}
                        </TableCell>
                        <TableCell className="text-xs text-muted-foreground">
                          {row.startedAt
                            ? formatInTimeZone(row.startedAt, browserTimeZone)
                            : "—"}
                        </TableCell>
                        <TableCell className="text-right">
                          <div className="flex flex-wrap justify-end gap-1.5">
                            {row.attemptId && (
                              <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                className="h-7 gap-1 rounded-lg px-2 text-xs"
                                onClick={() =>
                                  setViewingAttemptId(row.attemptId)
                                }
                              >
                                <EyeIcon className="size-3" />
                                View Answers
                              </Button>
                            )}
                            {canRemove && (
                              <Button
                                type="button"
                                variant="destructive"
                                size="sm"
                                className="h-7 gap-1 rounded-lg px-2 text-xs"
                                onClick={() => {
                                  setRemoveTarget(row)
                                  setRemoveReason("")
                                }}
                              >
                                <UserXIcon className="size-3" />
                                Remove
                              </Button>
                            )}
                            {row.attemptId && row.status !== "RESET" && (
                              <Button
                                type="button"
                                variant="outline"
                                size="sm"
                                className="h-7 gap-1 rounded-lg px-2 text-xs"
                                disabled={!canReset}
                                title={
                                  isWindowEnded
                                    ? "Reset is disabled after the assessment window has ended"
                                    : undefined
                                }
                                onClick={() => setResetTarget(row)}
                              >
                                <RotateCcwIcon className="size-3" />
                                Reset
                              </Button>
                            )}
                          </div>
                        </TableCell>
                      </TableRow>
                    )
                  })}
                </TableBody>
              </Table>
            </div>

            {data.totalPages > 1 && (
              <div className="flex items-center justify-between text-xs text-muted-foreground">
                <span>
                  Page {data.page + 1} of {data.totalPages} ({data.totalElements}{" "}
                  total)
                </span>
                <div className="flex items-center gap-2">
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    className="h-7 rounded-lg"
                    disabled={!data.hasPrevious}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                  >
                    Previous
                  </Button>
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    className="h-7 rounded-lg"
                    disabled={!data.hasNext}
                    onClick={() => setPage((p) => p + 1)}
                  >
                    Next
                  </Button>
                </div>
              </div>
            )}
          </>
        )}
      </CardContent>

      {/* Stop Assessment Confirmation */}
      <AlertDialog open={stopDialogOpen} onOpenChange={setStopDialogOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Stop assessment?</AlertDialogTitle>
            <AlertDialogDescription>
              This will immediately end all active attempts, score saved
              answers, block new starts, and release results to candidates.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={stopMutation.isPending}>
              Cancel
            </AlertDialogCancel>
            <Button
              type="button"
              variant="destructive"
              disabled={stopMutation.isPending}
              onClick={() => void handleStopConfirm()}
            >
              Confirm Stop
            </Button>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      {/* Remove Candidate Confirmation */}
      <AlertDialog
        open={Boolean(removeTarget)}
        onOpenChange={(open) => {
          if (!open && !removeMutation.isPending) {
            setRemoveTarget(null)
            setRemoveReason("")
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Remove candidate?</AlertDialogTitle>
            <AlertDialogDescription>
              Terminate the active attempt for{" "}
              <strong>{removeTarget?.candidateEmail}</strong>. Their saved
              answers will be preserved, and they will not be able to resume or
              view the review.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <div className="space-y-1.5">
            <Label htmlFor="remove-reason">Removal reason</Label>
            <Textarea
              id="remove-reason"
              value={removeReason}
              onChange={(e) => setRemoveReason(e.target.value)}
              placeholder="Enter reason for termination..."
              rows={3}
            />
          </div>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={removeMutation.isPending}>
              Cancel
            </AlertDialogCancel>
            <Button
              type="button"
              variant="destructive"
              disabled={
                removeMutation.isPending || removeReason.trim().length === 0
              }
              onClick={() => void handleRemoveConfirm()}
            >
              Confirm Remove
            </Button>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      {/* Reset Attempt Confirmation */}
      <AlertDialog
        open={Boolean(resetTarget)}
        onOpenChange={(open) => {
          if (!open && !resetMutation.isPending) {
            setResetTarget(null)
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Reset attempt?</AlertDialogTitle>
            <AlertDialogDescription>
              Keep the existing attempt for{" "}
              <strong>{resetTarget?.candidateEmail}</strong> for audit history
              and allow them to start a fresh attempt.
              {resetTarget?.terminationReason && (
                <>
                  <br />
                  <br />
                  Previous removal reason:{" "}
                  <strong>{resetTarget.terminationReason}</strong>
                </>
              )}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={resetMutation.isPending}>
              Cancel
            </AlertDialogCancel>
            <Button
              type="button"
              disabled={resetMutation.isPending}
              onClick={() => void handleResetConfirm()}
            >
              Confirm Reset
            </Button>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      {/* View Candidate Answers Dialog */}
      <Dialog
        open={Boolean(viewingAttemptId)}
        onOpenChange={(open) => {
          if (!open) {
            setViewingAttemptId(null)
          }
        }}
      >
        <DialogContent className="max-h-[85vh] max-w-3xl overflow-y-auto">
          <DialogHeader>
            <DialogTitle>Candidate Answers</DialogTitle>
            <DialogDescription>
              {detailQuery.data
                ? `${detailQuery.data.candidateName ?? detailQuery.data.candidateEmail} (${detailQuery.data.candidateEmail}) — ${detailQuery.data.status}${
                    detailQuery.data.score !== null &&
                    detailQuery.data.maxScore !== null
                      ? ` • ${detailQuery.data.score} / ${detailQuery.data.maxScore}`
                      : ""
                  }`
                : "Loading attempt details..."}
            </DialogDescription>
          </DialogHeader>

          {detailQuery.isLoading ? (
            <Skeleton className="h-48 w-full rounded-xl" />
          ) : detailQuery.isError || !detailQuery.data ? (
            <Alert variant="destructive" className="rounded-xl">
              <AlertCircleIcon />
              <AlertTitle>Unable to load answers</AlertTitle>
              <AlertDescription>
                {detailQuery.isError
                  ? parseApiError(detailQuery.error).message
                  : "Attempt details unavailable."}
              </AlertDescription>
            </Alert>
          ) : (
            <div className="space-y-4">
              {detailQuery.data.questions.map((question) => {
                const selectedIds =
                  question.candidateAnswer?.selectedOptionIds ?? []
                return (
                  <div
                    key={question.questionSnapshotId}
                    className="space-y-3 rounded-xl border border-border/70 p-4"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <Badge variant="secondary" className="font-mono">
                        Q{question.questionOrder + 1}
                      </Badge>
                      <Badge variant="outline" className="tabular-nums">
                        {question.marksAwarded ?? 0} / {question.marks} marks
                      </Badge>
                    </div>
                    <MarkdownRenderer content={question.promptMarkdown} />
                    <div className="space-y-1.5">
                      {question.options.map((opt) => {
                        const chosen = selectedIds.includes(
                          opt.optionSnapshotId,
                        )
                        return (
                          <div
                            key={opt.optionSnapshotId}
                            className={cn(
                              "flex items-start gap-2.5 rounded-lg border p-2.5 text-sm",
                              opt.correct
                                ? "border-emerald-500/50 bg-emerald-500/10"
                                : chosen
                                  ? "border-destructive/50 bg-destructive/10"
                                  : "border-border/60",
                            )}
                          >
                            {opt.correct ? (
                              <CheckCircle2Icon className="mt-0.5 size-4 shrink-0 text-emerald-600" />
                            ) : chosen ? (
                              <XCircleIcon className="mt-0.5 size-4 shrink-0 text-destructive" />
                            ) : (
                              <span className="mt-0.5 block size-4 shrink-0 rounded-full border border-border" />
                            )}
                            <div className="min-w-0 flex-1">
                              <MarkdownRenderer content={opt.labelMarkdown} />
                            </div>
                            {chosen && (
                              <Badge variant="outline" className="text-xs">
                                Selected
                              </Badge>
                            )}
                          </div>
                        )
                      })}
                    </div>
                    {question.explanationMarkdown && (
                      <div className="rounded-lg bg-muted/30 p-3 text-xs">
                        <p className="mb-1 font-semibold uppercase text-muted-foreground">
                          Explanation
                        </p>
                        <MarkdownRenderer
                          content={question.explanationMarkdown}
                        />
                      </div>
                    )}
                  </div>
                )
              })}
            </div>
          )}
        </DialogContent>
      </Dialog>
    </Card>
  )
}
