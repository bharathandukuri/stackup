import { useMemo, useState } from "react"
import {
  AlertCircleIcon,
  ArchiveIcon,
  ArrowLeftIcon,
  CheckCircle2Icon,
  ChevronDownIcon,
  ChevronUpIcon,
  EyeIcon,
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
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import {
  AssessmentActionDialog,
  type PendingAssessmentAction,
} from "@/features/assessments/components/assessment-action-dialog"
import { AssessmentAttemptsPanel } from "@/features/assessments/components/assessment-attempts-panel"
import { AssessmentInvitationsPanel } from "@/features/assessments/components/assessment-invitations-panel"
import {
  useArchiveAssessmentMutation,
  useReleaseResultsNowMutation,
  useUnpublishAssessmentMutation,
} from "@/features/assessments/hooks/use-assessments-queries"
import type {
  AssessmentDetail,
  AssessmentSummary,
} from "@/features/assessments/types/assessment"
import {
  canReleaseResultsNow,
  formatInTimeZone,
  formatResultReleasePolicyLabel,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import { summarizeQuestionPrompt } from "@/features/assessments/utils/question-prompt"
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
    resultReleasePolicy: detail.resultReleasePolicy,
    resultsReleaseAt: detail.resultsReleaseAt,
    resultsReleasedAt: detail.resultsReleasedAt,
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
  const releaseResultsMutation = useReleaseResultsNowMutation()

  const [pendingAction, setPendingAction] =
    useState<PendingAssessmentAction | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [pageError, setPageError] = useState<string | null>(null)
  const [isConflictError, setIsConflictError] = useState(false)
  const [expandedQuestionIds, setExpandedQuestionIds] = useState<Set<string>>(
    () => new Set(),
  )

  const sortedQuestions = useMemo(
    () =>
      [...assessment.questions].sort(
        (a, b) => a.questionOrder - b.questionOrder,
      ),
    [assessment.questions],
  )

  const allExpanded =
    sortedQuestions.length > 0 &&
    sortedQuestions.every((q) => expandedQuestionIds.has(q.id))

  const isPublished = assessment.status === "PUBLISHED"
  const isArchived = assessment.status === "ARCHIVED"
  const showReleaseResultsNow = canReleaseResultsNow(assessment)
  const isMutationPending =
    unpublishMutation.isPending ||
    archiveMutation.isPending ||
    releaseResultsMutation.isPending

  const toggleQuestion = (questionId: string) => {
    setExpandedQuestionIds((prev) => {
      const next = new Set(prev)
      if (next.has(questionId)) {
        next.delete(questionId)
      } else {
        next.add(questionId)
      }
      return next
    })
  }

  const toggleAllQuestions = () => {
    if (allExpanded) {
      setExpandedQuestionIds(new Set())
    } else {
      setExpandedQuestionIds(new Set(sortedQuestions.map((q) => q.id)))
    }
  }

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
              : "Returned to draft mode.",
        })
      } else if (pendingAction.type === "archive") {
        await archiveMutation.mutateAsync({
          assessmentId: assessment.id,
          input: { lockVersion: assessment.lockVersion },
        })
        notify.success("Assessment archived", {
          description: "Assessment archived with snapshot preserved.",
        })
      } else if (pendingAction.type === "release-results") {
        await releaseResultsMutation.mutateAsync({
          assessmentId: assessment.id,
          input: { lockVersion: assessment.lockVersion },
        })
        notify.success("Results released", {
          description: "Candidates can now view their scores and review.",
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
        parsed.code === API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT ||
          parsed.status === 409,
      )
      notify.error("Action failed", { description: message })
    }
  }

  return (
    <div className="space-y-5">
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
            <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground">
              <span className="inline-flex items-center gap-1">
                <LockIcon className="size-3" />
                {isArchived
                  ? "Archived · Read-only"
                  : "Snapshot locked · Read-only"}
              </span>
              <span className="inline-flex items-center gap-1">
                <GlobeIcon className="size-3" />
                {browserTimeZone}
              </span>
            </div>
          </div>
        </div>

        {(isPublished || showReleaseResultsNow) && (
          <div className="flex flex-wrap items-center gap-2">
            {showReleaseResultsNow && (
              <Button
                type="button"
                size="sm"
                disabled={isMutationPending}
                className="gap-1.5 rounded-xl"
                onClick={() => {
                  setActionError(null)
                  setPendingAction({
                    type: "release-results",
                    assessment: toSummary(assessment),
                  })
                }}
              >
                <EyeIcon className="size-3.5" />
                Release results now
              </Button>
            )}
            {isPublished && (
              <>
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
              </>
            )}
          </div>
        )}
      </div>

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

      <Tabs defaultValue="overview" className="space-y-4">
        <TabsList>
          <TabsTrigger value="overview">
            <span>Overview &amp; Questions</span>
            <Badge variant="secondary" className="h-5 px-1.5 text-[11px] tabular-nums">
              {sortedQuestions.length}
            </Badge>
          </TabsTrigger>
          <TabsTrigger value="invitations">
            <span>Invitations</span>
            {typeof assessment.activeInvitationCount === "number" && (
              <Badge
                variant="secondary"
                className="h-5 px-1.5 text-[11px] tabular-nums"
              >
                {assessment.activeInvitationCount}
              </Badge>
            )}
          </TabsTrigger>
          <TabsTrigger value="attempts">
            <span>Attempts &amp; Results</span>
          </TabsTrigger>
        </TabsList>

        <TabsContent value="overview" className="space-y-5">
          <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
            <CardHeader>
              <CardTitle className="text-base">Details &amp; Schedule</CardTitle>
              <CardDescription>
                {sortedQuestions.length}{" "}
                {sortedQuestions.length === 1 ? "question" : "questions"} ·{" "}
                {assessment.totalMarks} total marks ·{" "}
                {assessment.durationMinutes} min duration
              </CardDescription>
            </CardHeader>
            <CardContent className="space-y-5">
              <div className="grid gap-3 text-sm sm:grid-cols-2 lg:grid-cols-3">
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
                    Result release
                  </p>
                  <p className="font-medium text-foreground">
                    {formatResultReleasePolicyLabel(
                      assessment.resultReleasePolicy,
                    )}
                  </p>
                  {assessment.resultReleasePolicy === "SCHEDULED_AT" &&
                    assessment.resultsReleaseAt && (
                      <p className="text-xs text-muted-foreground">
                        {formatInTimeZone(
                          assessment.resultsReleaseAt,
                          browserTimeZone,
                        )}
                      </p>
                    )}
                  {assessment.resultsReleasedAt && (
                    <p className="text-xs text-emerald-700 dark:text-emerald-400">
                      Released early:{" "}
                      {formatInTimeZone(
                        assessment.resultsReleasedAt,
                        browserTimeZone,
                      )}
                    </p>
                  )}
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
                {assessment.stoppedAt && (
                  <div className="space-y-1 rounded-xl border border-destructive/40 bg-destructive/5 p-3">
                    <p className="text-xs font-medium text-destructive">
                      Stopped at
                    </p>
                    <p className="font-medium text-foreground">
                      {formatInTimeZone(assessment.stoppedAt, browserTimeZone)}
                    </p>
                  </div>
                )}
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
                    <MarkdownRenderer
                      content={assessment.instructionsMarkdown}
                    />
                  </div>
                </div>
              )}
            </CardContent>
          </Card>

          <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
            <CardHeader className="flex flex-row flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-2">
                <CardTitle className="text-base">
                  Frozen Question Snapshot
                </CardTitle>
                <Badge variant="secondary" className="tabular-nums">
                  {sortedQuestions.length}{" "}
                  {sortedQuestions.length === 1 ? "question" : "questions"}
                </Badge>
              </div>
              {sortedQuestions.length > 0 && (
                <Button
                  type="button"
                  variant="outline"
                  size="xs"
                  className="gap-1.5 rounded-lg"
                  onClick={toggleAllQuestions}
                >
                  {allExpanded ? (
                    <>
                      <ChevronUpIcon className="size-3.5" />
                      Collapse all
                    </>
                  ) : (
                    <>
                      <ChevronDownIcon className="size-3.5" />
                      Expand all
                    </>
                  )}
                </Button>
              )}
            </CardHeader>
            <CardContent className="space-y-3">
              {sortedQuestions.map((question, index) => {
                const isExpanded = expandedQuestionIds.has(question.id)
                const sortedOptions = [...question.options].sort(
                  (a, b) => a.optionOrder - b.optionOrder,
                )

                return (
                  <article
                    key={question.id}
                    className="rounded-2xl border border-border/75 bg-background/70"
                  >
                    <button
                      type="button"
                      aria-expanded={isExpanded}
                      onClick={() => toggleQuestion(question.id)}
                      className="flex w-full items-start justify-between gap-3 rounded-2xl p-4 text-left transition-colors hover:bg-muted/30"
                    >
                      <div className="min-w-0 flex-1 space-y-1.5">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <Badge
                            variant="outline"
                            className="font-mono text-xs"
                          >
                            Q{index + 1}
                          </Badge>
                          <Badge variant="secondary" className="text-[11px]">
                            {question.difficulty}
                          </Badge>
                          <Badge
                            variant="outline"
                            className="text-[11px] font-normal"
                          >
                            {question.selectionMode === "MULTI"
                              ? "Multi-select"
                              : "Single choice"}
                          </Badge>
                          <Badge
                            variant="secondary"
                            className="text-[11px] tabular-nums"
                          >
                            +{question.marks}{" "}
                            {question.marks === 1 ? "mark" : "marks"}
                          </Badge>
                          <Badge
                            variant="outline"
                            className="text-[11px] tabular-nums"
                          >
                            -{question.negativeMarks} negative
                          </Badge>
                        </div>

                        <p className="truncate text-sm font-medium text-foreground">
                          {summarizeQuestionPrompt(question.promptMarkdown)}
                        </p>
                      </div>

                      <span className="mt-0.5 inline-flex shrink-0 items-center text-muted-foreground">
                        {isExpanded ? (
                          <ChevronUpIcon className="size-4" />
                        ) : (
                          <ChevronDownIcon className="size-4" />
                        )}
                      </span>
                    </button>

                    {isExpanded && (
                      <div className="space-y-4 border-t border-border/60 p-4">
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
                                  variant={
                                    option.correct ? "default" : "outline"
                                  }
                                  className={cn(
                                    "mt-0.5 shrink-0 font-mono text-xs",
                                    option.correct &&
                                      "bg-emerald-600 text-white",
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
                      </div>
                    )}
                  </article>
                )
              })}
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="invitations">
          <AssessmentInvitationsPanel
            assessmentId={assessment.id}
            assessmentStatus={assessment.status}
          />
        </TabsContent>

        <TabsContent value="attempts">
          <AssessmentAttemptsPanel assessment={assessment} />
        </TabsContent>
      </Tabs>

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
