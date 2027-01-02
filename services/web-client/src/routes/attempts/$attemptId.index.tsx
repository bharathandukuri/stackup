import { Suspense, useEffect, useState } from "react"
import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  AlertTriangleIcon,
  ArrowLeftIcon,
  ArrowRightIcon,
  CheckCircle2Icon,
  ClockIcon,
  LayoutGridIcon,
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
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet"
import { Skeleton } from "@/components/ui/skeleton"
import {
  QuestionPaletteSidebar,
  type QuestionPaletteColumns,
  type QuestionPaletteLayout,
} from "@/features/attempts/components/question-palette-sidebar"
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

export const Route = createFileRoute("/attempts/$attemptId/")({
  validateSearch: (search) => attemptSearchSchema.parse(search),
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: AttemptWorkspaceRoute,
})

const ATTEMPT_PALETTE_CONFIG: {
  layout: QuestionPaletteLayout
  columns: QuestionPaletteColumns
  showStats: boolean
} = {
  layout: "grid",
  columns: 4,
  showStats: true,
}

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
  const [mobilePaletteOpen, setMobilePaletteOpen] = useState(false)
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
      <div className="flex h-screen flex-col bg-background">
        <div className="border-b border-border/70 px-4 py-3 sm:px-6">
          <Skeleton className="h-8 w-full rounded-xl" />
        </div>
        <div className="flex min-h-0 flex-1">
          <div className="hidden w-64 shrink-0 border-r border-border/70 p-4 lg:block">
            <Skeleton className="h-full w-full rounded-2xl" />
          </div>
          <main className="flex-1 p-6">
            <Skeleton className="mx-auto h-96 max-w-3xl rounded-2xl" />
          </main>
        </div>
      </div>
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

  const paletteItems = questions.map((question, idx) => ({
    id: question.questionSnapshotId,
    number: idx + 1,
    marks: question.marks,
    answered: isQuestionAnswered(
      question.questionType,
      answersByQuestion[question.questionSnapshotId],
    ),
  }))

  const answeredCount = paletteItems.filter((item) => item.answered).length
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
    setMobilePaletteOpen(false)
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

  const paletteSidebar = (
    <QuestionPaletteSidebar
      items={paletteItems}
      currentIndex={currentIndex}
      onSelectQuestion={goToQuestion}
      {...ATTEMPT_PALETTE_CONFIG}
    />
  )

  return (
    <div className="flex h-screen flex-col overflow-hidden bg-background">
      {/* Full-width distraction-free header */}
      <header className="z-20 shrink-0 border-b border-border/70 bg-background/95 backdrop-blur">
        <div className="flex w-full flex-wrap items-center justify-between gap-3 px-4 py-2.5 sm:px-6">
          <div className="flex min-w-0 items-center gap-3">
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="gap-1.5 rounded-xl lg:hidden"
              onClick={() => setMobilePaletteOpen(true)}
            >
              <LayoutGridIcon className="size-3.5" />
              <span className="tabular-nums">
                Questions ({answeredCount}/{totalQuestions})
              </span>
            </Button>
            <div className="hidden sm:block">
              <BrandMark layout="horizontal" showTagline={false} size="sm" />
            </div>
            <div className="hidden h-5 w-px bg-border sm:block" />
            <h1 className="truncate text-sm font-semibold sm:text-base">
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

      {/* Slim full-width alert strip below top bar */}
      {(timerUrgency !== "normal" ||
        (saveStatus === "error" && Boolean(saveErrorMessage))) && (
        <div className="shrink-0 space-y-2 border-b border-border/70 bg-muted/30 px-4 py-2 sm:px-6">
          {timerUrgency === "zero" ? (
            <Alert className="rounded-xl border-destructive/50 bg-destructive/10 py-2 text-destructive">
              <Loader2Icon className="animate-spin" />
              <AlertTitle>Time is up</AlertTitle>
              <AlertDescription>
                Your answers are locked and your saved work is being submitted
                automatically.
              </AlertDescription>
            </Alert>
          ) : timerUrgency === "critical" ? (
            <Alert variant="destructive" className="rounded-xl py-2">
              <AlertTriangleIcon />
              <AlertTitle>Less than 1 minute remaining</AlertTitle>
              <AlertDescription>
                Your attempt will lock and submit automatically when the timer
                reaches 00:00.
              </AlertDescription>
            </Alert>
          ) : timerUrgency === "warning" ? (
            <Alert className="rounded-xl border-amber-500/50 bg-amber-500/10 py-2 text-amber-800 dark:text-amber-200">
              <AlertTriangleIcon />
              <AlertTitle>Less than 5 minutes remaining</AlertTitle>
              <AlertDescription>
                Review your unanswered questions and submit before time runs
                out.
              </AlertDescription>
            </Alert>
          ) : null}

          {saveStatus === "error" && saveErrorMessage && (
            <Alert variant="destructive" className="rounded-xl py-2">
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
                  className="rounded-lg"
                  onClick={() => void retryFailedSaves()}
                >
                  Retry save
                </Button>
              </AlertDescription>
            </Alert>
          )}
        </div>
      )}

      {/* Split workspace: desktop left sidebar + centered scrollable question pane */}
      <div className="flex min-h-0 flex-1 overflow-hidden">
        <aside
          aria-label="Question palette"
          className="hidden w-66 shrink-0 border-r border-border/70 bg-card/50 lg:flex lg:flex-col"
        >
          {paletteSidebar}
        </aside>

        <main className="flex min-w-0 flex-1 flex-col overflow-y-auto">
          <div className="mx-auto w-full max-w-3xl flex-1 px-4 py-6 sm:px-8 sm:py-8">
            <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
              <CardContent className="pt-6">
                {activeQuestion && QuestionComponent ? (
                  <Suspense
                    fallback={<Skeleton className="h-64 w-full rounded-2xl" />}
                  >
                    <QuestionComponent
                      question={activeQuestion}
                      value={
                        answersByQuestion[activeQuestion.questionSnapshotId]
                      }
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
              </CardContent>
            </Card>
          </div>

          <div className="sticky bottom-0 z-10 border-t border-border/70 bg-background/95 backdrop-blur">
            <div className="mx-auto flex w-full max-w-3xl items-center justify-between px-4 py-3 sm:px-8">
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
              <span className="text-xs font-medium text-muted-foreground tabular-nums">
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
          </div>
        </main>
      </div>

      <Sheet open={mobilePaletteOpen} onOpenChange={setMobilePaletteOpen}>
        <SheetContent side="left" className="w-72 p-0 sm:max-w-xs">
          <SheetHeader className="sr-only">
            <SheetTitle>Question Palette</SheetTitle>
          </SheetHeader>
          {paletteSidebar}
        </SheetContent>
      </Sheet>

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
