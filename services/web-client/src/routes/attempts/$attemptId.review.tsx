import { useMemo } from "react"
import { Link, createFileRoute } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  CheckCircle2Icon,
  ClockIcon,
  GlobeIcon,
  LockIcon,
  RefreshCwIcon,
  ShieldAlertIcon,
  TrophyIcon,
  XCircleIcon,
} from "lucide-react"
import { BrandMark } from "@/components/brand/brand"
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
import { Skeleton } from "@/components/ui/skeleton"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import {
  useAttemptReviewQuery,
  useAttemptStatusQuery,
} from "@/features/attempts/hooks/use-attempts-queries"
import { parseApiError } from "@/lib/api-error"
import { requireAuthBeforeLoad } from "@/lib/route-guards"
import { cn } from "@/lib/utils"

export const Route = createFileRoute("/attempts/$attemptId/review")({
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: AttemptReviewPage,
})

export function AttemptReviewPage() {
  const { attemptId } = Route.useParams()
  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])
  const statusQuery = useAttemptStatusQuery(attemptId)
  const statusData = statusQuery.data

  const canFetchReview = Boolean(
    statusData &&
      statusData.resultsReleased &&
      statusData.status !== "TERMINATED" &&
      statusData.status !== "RESET" &&
      statusData.status !== "IN_PROGRESS",
  )

  const reviewQuery = useAttemptReviewQuery(attemptId, canFetchReview)

  return (
    <main className="mx-auto min-h-screen w-full max-w-4xl space-y-6 px-4 py-10">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <BrandMark layout="horizontal" showTagline={false} size="sm" />
        <div className="flex items-center gap-2">
          <Badge variant="outline" className="gap-1 text-xs">
            <GlobeIcon className="size-3" />
            {browserTimeZone}
          </Badge>
          <Button
            type="button"
            variant="outline"
            size="sm"
            className="gap-1.5 rounded-xl"
            nativeButton={false}
            render={<Link to="/attempts" />}
          >
            <ArrowLeftIcon className="size-3.5" />
            Back to Assessments
          </Button>
        </div>
      </div>

      {statusQuery.isLoading ? (
        <Skeleton className="h-48 w-full rounded-2xl" />
      ) : statusQuery.isError || !statusData ? (
        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>Unable to load attempt</AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
            <span>
              {statusQuery.isError
                ? parseApiError(statusQuery.error).message
                : "Attempt not found."}
            </span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="gap-1.5 rounded-xl"
              onClick={() => void statusQuery.refetch()}
            >
              <RefreshCwIcon className="size-3.5" />
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      ) : statusData.status === "TERMINATED" ? (
        <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
          <CardHeader>
            <div className="mb-2 flex size-11 items-center justify-center rounded-2xl bg-destructive/10 text-destructive">
              <ShieldAlertIcon className="size-5" />
            </div>
            <CardTitle>{statusData.title}</CardTitle>
            <CardDescription>
              This attempt was terminated by an administrator. Review is not
              available.
            </CardDescription>
          </CardHeader>
        </Card>
      ) : statusData.status === "RESET" ? (
        <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
          <CardHeader>
            <CardTitle>{statusData.title}</CardTitle>
            <CardDescription>
              This attempt was reset by an administrator.
            </CardDescription>
          </CardHeader>
        </Card>
      ) : statusData.status === "IN_PROGRESS" ? (
        <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
          <CardHeader>
            <CardTitle>{statusData.title}</CardTitle>
            <CardDescription>
              Your attempt is still in progress.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <Button
              type="button"
              size="sm"
              className="rounded-xl"
              nativeButton={false}
              render={<Link to="/attempts/$attemptId" params={{ attemptId }} />}
            >
              Resume Attempt
            </Button>
          </CardContent>
        </Card>
      ) : !statusData.resultsReleased ? (
        <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
          <CardHeader className="space-y-2">
            <div className="flex items-center gap-2">
              <Badge variant="secondary">{statusData.status}</Badge>
              <Badge variant="outline" className="gap-1">
                <LockIcon className="size-3" />
                Results pending
              </Badge>
            </div>
            <CardTitle className="text-2xl">{statusData.title}</CardTitle>
            <CardDescription>
              Your attempt has been{" "}
              {statusData.status === "SUBMITTED"
                ? "submitted"
                : statusData.status.toLowerCase()}
              . Scores, correct answers, and explanations will be available
              after the assessment closes.
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-2 text-sm text-muted-foreground">
            {statusData.submittedAt && (
              <p>
                Submitted at:{" "}
                <span className="font-medium text-foreground">
                  {formatInTimeZone(statusData.submittedAt, browserTimeZone)}
                </span>
              </p>
            )}
            {statusData.resultReleaseAt && (
              <p className="flex items-center gap-1.5">
                <ClockIcon className="size-3.5" />
                Results release at:{" "}
                <span className="font-medium text-foreground">
                  {formatInTimeZone(
                    statusData.resultReleaseAt,
                    browserTimeZone,
                  )}
                </span>
              </p>
            )}
          </CardContent>
        </Card>
      ) : reviewQuery.isLoading ? (
        <div className="space-y-4">
          <Skeleton className="h-32 w-full rounded-2xl" />
          <Skeleton className="h-64 w-full rounded-2xl" />
        </div>
      ) : reviewQuery.isError || !reviewQuery.data ? (
        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>Results unavailable</AlertTitle>
          <AlertDescription>
            {reviewQuery.isError
              ? parseApiError(reviewQuery.error).message
              : "Review could not be loaded."}
          </AlertDescription>
        </Alert>
      ) : (
        (() => {
          const review = reviewQuery.data
          return (
            <div className="space-y-6">
              <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
                <CardHeader className="flex flex-wrap items-start justify-between gap-4 sm:flex-row">
                  <div className="space-y-1.5">
                    <Badge variant="secondary">{review.status}</Badge>
                    <CardTitle className="text-2xl">{review.title}</CardTitle>
                    {review.submittedAt && (
                      <CardDescription>
                        Submitted{" "}
                        {formatInTimeZone(review.submittedAt, browserTimeZone)}
                      </CardDescription>
                    )}
                  </div>
                  <div className="rounded-2xl border border-primary/25 bg-primary/8 px-5 py-3 text-right">
                    <p className="flex items-center justify-end gap-1.5 text-xs font-medium text-muted-foreground">
                      <TrophyIcon className="size-3.5 text-primary" />
                      Total Score
                    </p>
                    <p className="mt-0.5 text-2xl font-bold tabular-nums">
                      {review.score} / {review.maxScore}
                    </p>
                  </div>
                </CardHeader>
              </Card>

              <div className="space-y-4">
                {review.questions.map((question) => {
                  const selectedIds =
                    question.candidateAnswer?.selectedOptionIds ?? []
                  return (
                    <Card
                      key={question.questionSnapshotId}
                      className="rounded-2xl border-border/70 bg-card/90 shadow-none"
                    >
                      <CardHeader className="pb-3">
                        <div className="flex flex-wrap items-center justify-between gap-2">
                          <div className="flex items-center gap-2">
                            <Badge variant="secondary" className="font-mono">
                              Q{question.questionOrder + 1}
                            </Badge>
                            <Badge variant="outline" className="tabular-nums">
                              {question.marksAwarded ?? 0} / {question.marks}{" "}
                              marks
                            </Badge>
                          </div>
                        </div>
                      </CardHeader>
                      <CardContent className="space-y-4">
                        <div className="rounded-xl border border-border/60 bg-background/60 p-4">
                          <MarkdownRenderer content={question.promptMarkdown} />
                        </div>

                        <div className="space-y-2">
                          {question.options.map((option) => {
                            const wasSelected = selectedIds.includes(
                              option.optionSnapshotId,
                            )
                            return (
                              <div
                                key={option.optionSnapshotId}
                                className={cn(
                                  "flex items-start gap-3 rounded-xl border p-3 text-sm",
                                  option.correct
                                    ? "border-emerald-500/50 bg-emerald-500/10"
                                    : wasSelected
                                      ? "border-destructive/50 bg-destructive/10"
                                      : "border-border/60 bg-background/40",
                                )}
                              >
                                <span className="mt-0.5 shrink-0">
                                  {option.correct ? (
                                    <CheckCircle2Icon className="size-4 text-emerald-600 dark:text-emerald-400" />
                                  ) : wasSelected ? (
                                    <XCircleIcon className="size-4 text-destructive" />
                                  ) : (
                                    <span className="block size-4 rounded-full border border-border" />
                                  )}
                                </span>
                                <div className="min-w-0 flex-1">
                                  <MarkdownRenderer
                                    content={option.labelMarkdown}
                                  />
                                </div>
                                {wasSelected && (
                                  <Badge variant="outline" className="text-xs">
                                    Your choice
                                  </Badge>
                                )}
                              </div>
                            )
                          })}
                        </div>

                        {question.explanationMarkdown &&
                          question.explanationMarkdown.trim().length > 0 && (
                            <div className="space-y-1.5 rounded-xl border border-border/60 bg-muted/25 p-4">
                              <p className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                                Explanation
                              </p>
                              <MarkdownRenderer
                                content={question.explanationMarkdown}
                              />
                            </div>
                          )}
                      </CardContent>
                    </Card>
                  )
                })}
              </div>
            </div>
          )
        })()
      )}
    </main>
  )
}
