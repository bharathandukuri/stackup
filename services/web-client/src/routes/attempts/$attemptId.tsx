import { Suspense, useEffect, useState } from "react"
import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  AlertTriangleIcon,
  ArrowLeftIcon,
  ArrowRightIcon,
  CheckCircle2Icon,
  ClockIcon,
  Loader2Icon,
  RefreshCwIcon,
  SendIcon,
  ShieldAlertIcon,
} from "lucide-react"
import { z } from "zod"
import { BrandMark } from "@/components/brand/brand"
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
import { Skeleton } from "@/components/ui/skeleton"
import {
  AttemptProvider,
  useAttemptContext,
} from "@/features/attempts/context/attempt-context"
import {
  QUESTION_REGISTRY,
  isQuestionAnswered,
} from "@/features/attempts/registry/question-registry"
import { requireAuthBeforeLoad } from "@/lib/route-guards"
import { cn } from "@/lib/utils"

const attemptSearchSchema = z.object({
  q: z.coerce.number().int().min(1).optional().catch(1),
})

export const Route = createFileRoute("/attempts/$attemptId")({
  validateSearch: (search) => attemptSearchSchema.parse(search),
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: AttemptWorkspaceRoute,
})

function formatCountdown(ms: number | null): string {
  if (ms === null) {
    return "--:--"
  }
  const totalSeconds = Math.max(0, Math.floor(ms / 1000))
  const hours = Math.floor(totalSeconds / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  const pad = (n: number) => String(n).padStart(2, "0")
  if (hours > 0) {
    return `${pad(hours)}:${pad(minutes)}:${pad(seconds)}`
  }
  return `${pad(minutes)}:${pad(seconds)}`
}

function AttemptWorkspaceRoute() {
  const { attemptId } = Route.useParams()
  return (
    <AttemptProvider attemptId={attemptId}>
      <AttemptWorkspaceContent attemptId={attemptId} />
    </AttemptProvider>
  )
}

const FIVE_MINUTES_MS = 5 * 60 * 1000
const ONE_MINUTE_MS = 60 * 1000

export function AttemptWorkspaceContent({ attemptId }: { attemptId: string }) {
  const { q } = Route.useSearch()
  const navigate = useNavigate()
  const [submitDialogOpen, setSubmitDialogOpen] = useState(false)
  const {
    session,
    isLoading,
    loadError,
    terminalBlock,
    answersByQuestion,
    saveStatus,
    saveErrorMessage,
    failedQuestions,
    remainingMs,
    isLocked,
    isSubmitting,
    submitError,
    submittedResult,
    updateAnswer,
    retryFailedSaves,
    submitAttempt,
    reloadSession,
  } = useAttemptContext()

  useEffect(() => {
    if (!submittedResult) {
      return
    }
    void navigate({
      to: "/attempts/$attemptId/review",
      params: { attemptId },
      replace: true,
    })
  }, [submittedResult, navigate, attemptId])

  if (isLoading) {
    return (
      <main className="mx-auto min-h-screen w-full max-w-5xl space-y-6 px-4 py-8">
        <Skeleton className="h-14 w-full rounded-2xl" />
        <div className="grid gap-6 lg:grid-cols-[1fr_260px]">
          <Skeleton className="h-96 w-full rounded-2xl" />
          <Skeleton className="h-64 w-full rounded-2xl" />
        </div>
      </main>
    )
  }

  if (terminalBlock) {
    const isTakeover = terminalBlock.kind === "TAKEN_OVER"
    return (
      <main className="mx-auto flex min-h-screen w-full max-w-lg items-center px-4 py-12">
        <Card className="w-full rounded-2xl border-border/70 bg-card/90 shadow-none">
          <CardHeader>
            <div className="mb-2 flex size-11 items-center justify-center rounded-2xl bg-destructive/10 text-destructive">
              <ShieldAlertIcon className="size-5" />
            </div>
            <CardTitle>
              {terminalBlock.kind === "TAKEN_OVER"
                ? "Session taken over"
                : terminalBlock.kind === "STOPPED"
                  ? "Assessment stopped"
                  : terminalBlock.kind === "TERMINATED"
                    ? "Attempt terminated"
                    : terminalBlock.kind === "EXPIRED"
                      ? "Time expired"
                      : "Attempt finalized"}
            </CardTitle>
            <CardDescription>{terminalBlock.message}</CardDescription>
          </CardHeader>
          <CardContent className="flex flex-wrap items-center gap-2">
            {isTakeover && (
              <Button
                type="button"
                size="sm"
                className="gap-1.5 rounded-xl"
                onClick={() => void reloadSession()}
              >
                <RefreshCwIcon className="size-3.5" />
                Resume in this tab
              </Button>
            )}
            <Button
              type="button"
              variant={isTakeover ? "outline" : "default"}
              size="sm"
              className="rounded-xl"
              nativeButton={false}
              render={<Link to="/attempts" />}
            >
              Back to Assessments
            </Button>
          </CardContent>
        </Card>
      </main>
    )
  }

  if (loadError || !session) {
    return (
      <main className="mx-auto flex min-h-screen w-full max-w-lg items-center px-4 py-12">
        <Card className="w-full rounded-2xl border-border/70 bg-card/90 shadow-none">
          <CardHeader>
            <CardTitle>Unable to load attempt</CardTitle>
            <CardDescription>
              {loadError ?? "Attempt session could not be restored."}
            </CardDescription>
          </CardHeader>
          <CardContent className="flex flex-wrap items-center gap-2">
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="gap-1.5 rounded-xl"
              onClick={() => void reloadSession()}
            >
              <RefreshCwIcon className="size-3.5" />
              Retry
            </Button>
            <Button
              type="button"
              size="sm"
              className="rounded-xl"
              nativeButton={false}
              render={<Link to="/attempts" />}
            >
              Back to Assessments
            </Button>
          </CardContent>
        </Card>
      </main>
    )
  }

  const questions = session.paper.questions
  const totalQuestions = questions.length
  const currentIndex = Math.min(
    Math.max(0, (q ?? 1) - 1),
    Math.max(0, totalQuestions - 1),
  )
  const activeQuestion = questions[currentIndex]

  const answeredCount = questions.filter((question) =>
    isQuestionAnswered(
      question.questionType,
      answersByQuestion[question.questionSnapshotId],
    ),
  ).length
  const unansweredCount = Math.max(0, totalQuestions - answeredCount)

  const timerUrgency =
    remainingMs === null
      ? "normal"
      : remainingMs <= 0
        ? "zero"
        : remainingMs <= ONE_MINUTE_MS
          ? "critical"
          : remainingMs <= FIVE_MINUTES_MS
            ? "warning"
            : "normal"

  const goToQuestion = (questionNumber: number) => {
    void navigate({
      to: "/attempts/$attemptId",
      params: { attemptId },
      search: { q: questionNumber },
      replace: true,
    })
  }

  const registryEntry = activeQuestion
    ? QUESTION_REGISTRY[activeQuestion.questionType]
    : null
  const QuestionComponent = registryEntry?.Component

  return (
    <div className="min-h-screen bg-background">
      <header className="sticky top-0 z-20 border-b border-border/70 bg-background/95 backdrop-blur">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-3 px-4 py-3">
          <div className="flex items-center gap-3">
            <BrandMark layout="horizontal" showTagline={false} size="sm" />
            <div className="hidden h-5 w-px bg-border sm:block" />
            <h1 className="max-w-xs truncate text-sm font-semibold sm:max-w-md sm:text-base">
              {session.title}
            </h1>
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            <div
              role="status"
              aria-live="polite"
              className="flex items-center gap-1.5 text-xs"
            >
              {saveStatus === "saving" ? (
                <Badge variant="secondary" className="gap-1.5">
                  <Loader2Icon className="size-3 animate-spin" />
                  Saving...
                </Badge>
              ) : saveStatus === "error" ? (
                <div className="flex items-center gap-1.5">
                  <Badge variant="destructive" className="gap-1">
                    <AlertCircleIcon className="size-3" />
                    Not saved
                  </Badge>
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    className="h-6 rounded-lg px-2 text-xs"
                    onClick={() => void retryFailedSaves()}
                  >
                    Retry
                  </Button>
                </div>
              ) : saveStatus === "saved" ? (
                <Badge
                  variant="outline"
                  className="gap-1 text-emerald-600 dark:text-emerald-400"
                >
                  <CheckCircle2Icon className="size-3" />
                  Saved
                </Badge>
              ) : (
                <Badge variant="outline" className="text-muted-foreground">
                  Not answered yet
                </Badge>
              )}
            </div>

            <Badge
              variant={
                timerUrgency === "critical" || timerUrgency === "zero"
                  ? "destructive"
                  : "outline"
              }
              className={cn(
                "gap-1.5 px-3 py-1 font-mono text-sm tabular-nums",
                timerUrgency === "warning" &&
                  "border-amber-500/60 bg-amber-500/10 text-amber-700 dark:text-amber-300",
              )}
              aria-label="Time remaining"
            >
              <ClockIcon className="size-3.5" />
              {formatCountdown(remainingMs)}
            </Badge>

            <Button
              type="button"
              size="sm"
              className="gap-1.5 rounded-xl"
              disabled={isLocked}
              onClick={() => setSubmitDialogOpen(true)}
            >
              <SendIcon className="size-3.5" />
              Submit
            </Button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-6xl space-y-5 px-4 py-6">
        {timerUrgency === "zero" ? (
          <Alert className="rounded-2xl border-destructive/50 bg-destructive/10 text-destructive">
            <Loader2Icon className="animate-spin" />
            <AlertTitle>Time is up</AlertTitle>
            <AlertDescription>
              Your answers are locked and your saved work is being submitted
              automatically.
            </AlertDescription>
          </Alert>
        ) : timerUrgency === "critical" ? (
          <Alert variant="destructive" className="rounded-2xl">
            <AlertTriangleIcon />
            <AlertTitle>Less than 1 minute remaining</AlertTitle>
            <AlertDescription>
              Your attempt will lock and submit automatically when the timer
              reaches 00:00.
            </AlertDescription>
          </Alert>
        ) : timerUrgency === "warning" ? (
          <Alert className="rounded-2xl border-amber-500/50 bg-amber-500/10 text-amber-800 dark:text-amber-200">
            <AlertTriangleIcon />
            <AlertTitle>Less than 5 minutes remaining</AlertTitle>
            <AlertDescription>
              Review your unanswered questions and submit before time runs out.
            </AlertDescription>
          </Alert>
        ) : null}

        {saveStatus === "error" && saveErrorMessage && (
          <Alert variant="destructive" className="rounded-2xl">
            <AlertCircleIcon />
            <AlertTitle>
              Answer not saved
              {failedQuestions.length > 0
                ? ` (${failedQuestions.map((fq) => `Question ${fq.questionOrder + 1}`).join(", ")})`
                : ""}
            </AlertTitle>
            <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
              <span>{saveErrorMessage}</span>
              <Button
                type="button"
                variant="outline"
                size="sm"
                className="rounded-xl"
                onClick={() => void retryFailedSaves()}
              >
                Retry save
              </Button>
            </AlertDescription>
          </Alert>
        )}

        <div className="grid gap-6 lg:grid-cols-[1fr_270px]">
          <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
            <CardContent className="space-y-6 pt-6">
              {activeQuestion && QuestionComponent ? (
                <Suspense
                  fallback={<Skeleton className="h-64 w-full rounded-2xl" />}
                >
                  <QuestionComponent
                    question={activeQuestion}
                    value={answersByQuestion[activeQuestion.questionSnapshotId]}
                    disabled={isLocked}
                    onChange={(nextPayload) =>
                      updateAnswer(activeQuestion, nextPayload)
                    }
                  />
                </Suspense>
              ) : (
                <p className="text-sm text-muted-foreground">
                  No questions found in this assessment.
                </p>
              )}

              <div className="flex items-center justify-between border-t border-border/60 pt-4">
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="gap-1.5 rounded-xl"
                  disabled={currentIndex <= 0}
                  onClick={() => goToQuestion(currentIndex)}
                >
                  <ArrowLeftIcon className="size-3.5" />
                  Previous
                </Button>
                <span className="text-xs text-muted-foreground tabular-nums">
                  Question {currentIndex + 1} of {totalQuestions}
                </span>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="gap-1.5 rounded-xl"
                  disabled={currentIndex >= totalQuestions - 1}
                  onClick={() => goToQuestion(currentIndex + 2)}
                >
                  Next
                  <ArrowRightIcon className="size-3.5" />
                </Button>
              </div>
            </CardContent>
          </Card>

          <aside className="space-y-4">
            <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
              <CardHeader className="pb-3">
                <CardTitle className="text-sm font-semibold">
                  Questions ({answeredCount}/{totalQuestions})
                </CardTitle>
                <CardDescription className="text-xs">
                  Jump directly to any question
                </CardDescription>
              </CardHeader>
              <CardContent className="grid grid-cols-5 gap-2">
                {questions.map((question, idx) => {
                  const isCurrent = idx === currentIndex
                  const answered = isQuestionAnswered(
                    question.questionType,
                    answersByQuestion[question.questionSnapshotId],
                  )
                  return (
                    <button
                      key={question.questionSnapshotId}
                      type="button"
                      onClick={() => goToQuestion(idx + 1)}
                      aria-current={isCurrent ? "step" : undefined}
                      className={cn(
                        "flex h-9 items-center justify-center rounded-xl border text-xs font-semibold tabular-nums transition-colors",
                        isCurrent
                          ? "border-primary bg-primary text-primary-foreground"
                          : answered
                            ? "border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300"
                            : "border-border/70 bg-background hover:bg-muted/60",
                      )}
                    >
                      {idx + 1}
                    </button>
                  )
                })}
              </CardContent>
            </Card>
          </aside>
        </div>
      </main>

      <AlertDialog open={submitDialogOpen} onOpenChange={setSubmitDialogOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Submit assessment?</AlertDialogTitle>
            <AlertDialogDescription>
              {unansweredCount > 0
                ? `You have ${unansweredCount} unanswered ${
                    unansweredCount === 1 ? "question" : "questions"
                  } out of ${totalQuestions}. Once submitted, you cannot change your answers.`
                : `All ${totalQuestions} questions are answered. Once submitted, you cannot change your answers.`}
            </AlertDialogDescription>
          </AlertDialogHeader>

          {(submitError || failedQuestions.length > 0) && (
            <Alert variant="destructive" className="rounded-xl">
              <AlertCircleIcon />
              <AlertTitle>Pending saves failed</AlertTitle>
              <AlertDescription className="space-y-2">
                <p>
                  {submitError ??
                    `Could not save ${failedQuestions
                      .map((fq) => `Question ${fq.questionOrder + 1}`)
                      .join(", ")}.`}
                </p>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="rounded-lg"
                  disabled={isSubmitting}
                  onClick={() => void retryFailedSaves()}
                >
                  Retry failed saves
                </Button>
              </AlertDescription>
            </Alert>
          )}

          <AlertDialogFooter>
            <AlertDialogCancel disabled={isSubmitting}>Cancel</AlertDialogCancel>
            <Button
              type="button"
              disabled={isSubmitting}
              className="gap-1.5"
              onClick={() => void submitAttempt()}
            >
              {isSubmitting && <Loader2Icon className="size-4 animate-spin" />}
              Confirm Submit
            </Button>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}
