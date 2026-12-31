import { useMemo, useState } from "react"
import {
  AlertCircleIcon,
  ArchiveIcon,
  ArrowLeftIcon,
  CheckCircle2Icon,
  GlobeIcon,
  LockIcon,
  RefreshCwIcon,
  RotateCcwIcon,
} from "lucide-react"
import { cn } from "cn"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import {
  AssessmentActionDialog,
  type PendingAssessmentAction,
} from "@/features/assessments/components/assessment-action-dialog"
import { AssessmentAttemptsPanel } from "@/features/assessments/components/assessment-attempts-panel"
import { AssessmentInvitationsPanel } from "@/features/assessments/components/assessment-invitations-panel"
import {
  useArchiveAssessmentMutation,
  useUnpublishAssessmentMutation,
} from "@/features/assessments/hooks/use-assessments-queries"
import type {
  AssessmentDetail,
  AssessmentSummary,
} from "@/features/assessments/types/assessment"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const OPTION_LETTERS = ["A", "B", "C", "D", "E", "F"] as const

export interface AssessmentReadonlyViewProps {
  assessment: AssessmentDetail
  onBack?: () => void
  onReloadLatest?: () => Promise<void> | void
}

function toSummary(detail: AssessmentDetail): AssessmentSummary {
  return {
    id: detail.id,
    title: detail.title,
    status: detail.status,
    windowState: detail.windowState,
    durationMinutes: detail.durationMinutes,
    startsAt: detail.startsAt,
    endsAt: detail.endsAt,
    publishedAt: detail.publishedAt,
    archivedAt: detail.archivedAt,
    questionCount: detail.questions.length,
    totalMarks: detail.totalMarks,
    lockVersion: detail.lockVersion,
    activeInvitationCount: detail.activeInvitationCount,
    createdAt: detail.createdAt,
    updatedAt: detail.updatedAt,
  }
}

export function AssessmentReadonlyView({
  assessment,
  onBack,
  onReloadLatest,
}: AssessmentReadonlyViewProps) {
  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])
  const unpublishMutation = useUnpublishAssessmentMutation()
  const archiveMutation = useArchiveAssessmentMutation()

  const [pendingAction, setPendingAction] =
    useState<PendingAssessmentAction | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [pageError, setPageError] = useState<string | null>(null)
  const [isConflictError, setIsConflictError] = useState(false)

  const sortedQuestions = useMemo(
    () =>
      [...assessment.questions].sort(
        (a, b) => a.questionOrder - b.questionOrder,
      ),
    [assessment.questions],
  )

  const isPublished = assessment.status === "PUBLISHED"
  const isArchived = assessment.status === "ARCHIVED"
  const isMutationPending =
    unpublishMutation.isPending || archiveMutation.isPending

  const handleConfirmAction = async () => {
    if (!pendingAction) {
      return
    }
    setActionError(null)
    setPageError(null)
    setIsConflictError(false)

    try {
      if (pendingAction.type === "unpublish") {
        const unpublished = await unpublishMutation.mutateAsync({
          assessmentId: assessment.id,
          input: { lockVersion: assessment.lockVersion },
        })
        const activeInvites =
          unpublished.activeInvitationCount ??
          assessment.activeInvitationCount ??
          0
        notify.success("Assessment unpublished", {
          description:
            activeInvites > 0
              ? `Returned to draft. ${activeInvites} active invitation${activeInvites === 1 ? "" : "s"} kept—resend emails after republishing.`
              : "Returned to draft mode with edits enabled.",
        })
      } else if (pendingAction.type === "archive") {
        await archiveMutation.mutateAsync({
          assessmentId: assessment.id,
          input: { lockVersion: assessment.lockVersion },
        })
        notify.success("Assessment archived", {
          description: "Assessment permanently archived with snapshot preserved.",
        })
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
      setPageError(message)
      setIsConflictError(
        parsed.code === API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT,
      )
      notify.error("Action failed", { description: message })
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="flex flex-wrap items-center gap-3">
          {onBack && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="gap-1.5 rounded-xl"
              onClick={onBack}
            >
              <ArrowLeftIcon className="size-3.5" />
              Back to Assessments
            </Button>
          )}
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-2xl font-semibold tracking-tight">
                {assessment.title}
              </h1>
              <Badge variant={isPublished ? "default" : "secondary"}>
                {assessment.status}
              </Badge>
              <Badge variant="outline">{assessment.windowState}</Badge>
              <Badge variant="secondary" className="font-mono text-xs">
                v{assessment.lockVersion}
              </Badge>
            </div>
            <p className="mt-0.5 flex items-center gap-1.5 text-xs text-muted-foreground">
              <GlobeIcon className="size-3" />
              Browser time zone: {browserTimeZone}
            </p>
          </div>
        </div>

        {isPublished && (
          <div className="flex flex-wrap items-center gap-2">
            <Button
              type="button"
              variant="outline"
              size="sm"
              disabled={isMutationPending}
              className="gap-1.5 rounded-xl"
              onClick={() => {
                setActionError(null)
                setPendingAction({
                  type: "unpublish",
                  assessment: toSummary(assessment),
                })
              }}
            >
              <RotateCcwIcon className="size-3.5" />
              Unpublish
            </Button>
            <Button
              type="button"
              variant="destructive"
              size="sm"
              disabled={isMutationPending}
              className="gap-1.5 rounded-xl"
              onClick={() => {
                setActionError(null)
                setPendingAction({
                  type: "archive",
                  assessment: toSummary(assessment),
                })
              }}
            >
              <ArchiveIcon className="size-3.5" />
              Archive
            </Button>
          </div>
        )}
      </div>

      <Alert className="rounded-2xl border-border/80 bg-muted/30">
        <LockIcon />
        <AlertTitle>
          {isArchived
            ? "Archived assessment snapshot (permanent)"
            : "Published assessment snapshot (read-only)"}
        </AlertTitle>
        <AlertDescription>
          {isArchived
            ? "This assessment has been permanently archived with its historical question snapshot preserved. It cannot be edited or unarchived."
            : "All fields, schedule, marks, and questions are frozen while published. Later MCQ edits will not affect this snapshot. Unpublish to return to draft."}
        </AlertDescription>
      </Alert>

      {pageError && (
        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>
            {isConflictError ? "Version conflict detected" : "Action failed"}
          </AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
            <span>{pageError}</span>
            {isConflictError && onReloadLatest && (
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg bg-background text-foreground"
                onClick={() => void onReloadLatest()}
              >
                <RefreshCwIcon className="size-3" />
                Reload latest assessment
              </Button>
            )}
          </AlertDescription>
        </Alert>
      )}

      <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
        <CardHeader>
          <CardTitle className="text-base">Details &amp; Schedule</CardTitle>
          <CardDescription>
            {sortedQuestions.length}{" "}
            {sortedQuestions.length === 1 ? "question" : "questions"} ·{" "}
            {assessment.totalMarks} total marks · {assessment.durationMinutes}{" "}
            min duration
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-5">
          <div className="grid gap-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
            <div className="space-y-1 rounded-xl border border-border/70 bg-background/60 p-3">
              <p className="text-xs font-medium text-muted-foreground">
                Starts at
              </p>
              <p className="font-medium text-foreground">
                {formatInTimeZone(assessment.startsAt, browserTimeZone)}
              </p>
            </div>
            <div className="space-y-1 rounded-xl border border-border/70 bg-background/60 p-3">
              <p className="text-xs font-medium text-muted-foreground">
                Ends at
              </p>
              <p className="font-medium text-foreground">
                {formatInTimeZone(assessment.endsAt, browserTimeZone)}
              </p>
            </div>
            <div className="space-y-1 rounded-xl border border-border/70 bg-background/60 p-3">
              <p className="text-xs font-medium text-muted-foreground">
                Published at
              </p>
              <p className="font-medium text-foreground">
                {formatInTimeZone(assessment.publishedAt, browserTimeZone)}
              </p>
            </div>
            <div className="space-y-1 rounded-xl border border-border/70 bg-background/60 p-3">
              <p className="text-xs font-medium text-muted-foreground">
                Archived at
              </p>
              <p className="font-medium text-foreground">
                {formatInTimeZone(assessment.archivedAt, browserTimeZone)}
              </p>
            </div>
          </div>

          {assessment.description && (
            <div className="space-y-1.5">
              <h3 className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                Description
              </h3>
              <p className="text-sm whitespace-pre-wrap text-foreground">
                {assessment.description}
              </p>
            </div>
          )}

          {assessment.instructionsMarkdown && (
            <div className="space-y-1.5">
              <h3 className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                Candidate Instructions
              </h3>
              <div className="rounded-2xl border border-border/70 bg-muted/20 p-4">
                <MarkdownRenderer content={assessment.instructionsMarkdown} />
              </div>
            </div>
          )}
        </CardContent>
      </Card>

      <AssessmentInvitationsPanel
        assessmentId={assessment.id}
        assessmentStatus={assessment.status}
      />

      <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
        <CardHeader>
          <CardTitle className="text-base">
            Frozen Question Snapshot ({sortedQuestions.length})
          </CardTitle>
          <CardDescription>
            Exact question prompts, answer choices, correctness, explanations,
            and marks captured at publish time.
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          {sortedQuestions.map((question, index) => {
            const sortedOptions = [...question.options].sort(
              (a, b) => a.optionOrder - b.optionOrder,
            )

            return (
              <article
                key={question.id}
                className="space-y-4 rounded-2xl border border-border/75 bg-background/70 p-4"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <Badge variant="outline" className="font-mono text-xs">
                      Q{index + 1}
                    </Badge>
                    <Badge variant="secondary" className="text-xs">
                      {question.difficulty}
                    </Badge>
                    <Badge variant="outline" className="text-xs font-normal">
                      {question.selectionMode === "MULTI"
                        ? "Multi-select"
                        : "Single choice"}
                    </Badge>
                  </div>

                  <div className="flex flex-wrap items-center gap-2 text-xs tabular-nums">
                    <Badge variant="secondary">
                      +{question.marks}{" "}
                      {question.marks === 1 ? "mark" : "marks"}
                    </Badge>
                    <Badge variant="outline">
                      -{question.negativeMarks} negative
                    </Badge>
                  </div>
                </div>

                <div className="rounded-xl border border-border/70 bg-muted/20 p-3.5">
                  <MarkdownRenderer content={question.promptMarkdown} />
                </div>

                <div className="space-y-2">
                  {sortedOptions.map((option, optIdx) => {
                    const letter =
                      OPTION_LETTERS[optIdx] ?? String(optIdx + 1)
                    return (
                      <div
                        key={option.id}
                        className={cn(
                          "flex items-start gap-3 rounded-xl border px-3.5 py-2.5",
                          option.correct
                            ? "border-emerald-500/50 bg-emerald-500/8"
                            : "border-border/70 bg-card/60",
                        )}
                      >
                        <Badge
                          variant={option.correct ? "default" : "outline"}
                          className={cn(
                            "mt-0.5 shrink-0 font-mono text-xs",
                            option.correct && "bg-emerald-600 text-white",
                          )}
                        >
                          {letter}
                        </Badge>
                        <div className="min-w-0 flex-1">
                          <MarkdownRenderer
                            content={option.labelMarkdown}
                            variant="compact"
                          />
                        </div>
                        {option.correct && (
                          <CheckCircle2Icon
                            aria-label="Correct option"
                            className="mt-0.5 size-4 shrink-0 text-emerald-600 dark:text-emerald-400"
                          />
                        )}
                      </div>
                    )
                  })}
                </div>

                {question.explanationMarkdown &&
                  question.explanationMarkdown.trim().length > 0 && (
                    <div className="space-y-1.5">
                      <p className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                        Explanation
                      </p>
                      <div className="rounded-xl border border-border/70 bg-muted/20 p-3.5">
                        <MarkdownRenderer
                          content={question.explanationMarkdown}
                        />
                      </div>
                    </div>
                  )}
              </article>
            )
          })}
        </CardContent>
      </Card>

      <AssessmentAttemptsPanel assessment={assessment} />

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
