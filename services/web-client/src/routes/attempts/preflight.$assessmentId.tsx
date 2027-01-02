import { useId, useMemo, useState } from "react"
import { Link, createFileRoute, useNavigate } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  CalendarClockIcon,
  ClockIcon,
  FileTextIcon,
  GlobeIcon,
  InfoIcon,
  ListChecksIcon,
  Loader2Icon,
  PlayIcon,
  RefreshCwIcon,
  ScaleIcon,
  ShieldAlertIcon,
  TrophyIcon,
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
import { Checkbox } from "@/components/ui/checkbox"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import { Separator } from "@/components/ui/separator"
import { Skeleton } from "@/components/ui/skeleton"
import { useAttemptPreflightQuery } from "@/features/assessments/hooks/use-assessment-invitations"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import { useStartAttemptMutation } from "@/features/attempts/hooks/use-attempts-queries"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"
import { requireAuthBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/attempts/preflight/$assessmentId")({
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: CandidatePreflightPage,
})

export function CandidatePreflightPage() {
  const { assessmentId } = Route.useParams()
  const navigate = useNavigate()
  const ackCheckboxId = useId()
  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])
  const preflightQuery = useAttemptPreflightQuery(assessmentId)
  const startMutation = useStartAttemptMutation()
  const [startErrorState, setStartErrorState] = useState<{
    assessmentId: string
    message: string
  } | null>(null)
  const [acknowledgedForId, setAcknowledgedForId] = useState<string | null>(
    null,
  )

  const acknowledged = acknowledgedForId === assessmentId
  const startError =
    startErrorState?.assessmentId === assessmentId
      ? startErrorState.message
      : null

  const handleStart = async () => {
    if (!acknowledged) {
      return
    }
    setStartErrorState(null)
    try {
      const session = await startMutation.mutateAsync(assessmentId)
      await navigate({
        to: "/attempts/$attemptId",
        params: { attemptId: session.attemptId },
        search: { q: 1 },
      })
    } catch (err) {
      setStartErrorState({
        assessmentId,
        message: parseApiError(err).message,
      })
    }
  }

  return (
    <div className="min-h-screen bg-background">
      <header className="sticky top-0 z-20 border-b border-border/70 bg-background/90 backdrop-blur-md">
        <div className="mx-auto flex h-14 max-w-5xl items-center justify-between gap-3 px-4 sm:px-6">
          <BrandMark layout="horizontal" showTagline={false} size="sm" />
          <div className="flex items-center gap-2">
            <Badge
              variant="outline"
              className="hidden gap-1 text-xs sm:inline-flex"
            >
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
      </header>

      <main className="mx-auto w-full max-w-5xl px-4 py-8 sm:px-6">
        {preflightQuery.isLoading ? (
          <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_340px]">
            <div className="space-y-4">
              <Skeleton className="h-36 w-full rounded-2xl" />
              <Skeleton className="h-44 w-full rounded-2xl" />
              <Skeleton className="h-40 w-full rounded-2xl" />
            </div>
            <Skeleton className="h-80 w-full rounded-2xl" />
          </div>
        ) : preflightQuery.isError || !preflightQuery.data ? (
          (() => {
            const parsed = preflightQuery.isError
              ? parseApiError(preflightQuery.error)
              : {
                  status: 404,
                  code: API_ERROR_CODES.RESOURCE_NOT_FOUND,
                  message: "Assessment not found.",
                }
            const isForbidden =
              parsed.status === 403 ||
              parsed.code === API_ERROR_CODES.ACCESS_DENIED
            const isNotFound =
              parsed.status === 404 ||
              parsed.code === API_ERROR_CODES.RESOURCE_NOT_FOUND

            return (
              <Card className="mx-auto max-w-xl rounded-2xl border-border/70 bg-card/90 shadow-none">
                <CardHeader>
                  <div className="mb-2 flex size-11 items-center justify-center rounded-2xl bg-destructive/10 text-destructive">
                    {isForbidden ? (
                      <ShieldAlertIcon className="size-5" />
                    ) : (
                      <AlertCircleIcon className="size-5" />
                    )}
                  </div>
                  <CardTitle className="text-lg">
                    {isForbidden
                      ? "Access denied"
                      : isNotFound
                        ? "Assessment unavailable"
                        : "Unable to load assessment"}
                  </CardTitle>
                  <CardDescription>{parsed.message}</CardDescription>
                </CardHeader>
                <CardContent className="flex flex-wrap items-center gap-2">
                  {!isForbidden && !isNotFound && (
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      className="gap-1.5 rounded-xl"
                      onClick={() => void preflightQuery.refetch()}
                    >
                      <RefreshCwIcon className="size-3.5" />
                      Retry
                    </Button>
                  )}
                  <Button
                    type="button"
                    size="sm"
                    className="rounded-xl"
                    nativeButton={false}
                    render={<Link to="/attempts" />}
                  >
                    Return to Assessments
                  </Button>
                </CardContent>
              </Card>
            )
          })()
        ) : (
          (() => {
            const preflight = preflightQuery.data
            const hasInstructions = Boolean(
              preflight.instructionsMarkdown &&
                preflight.instructionsMarkdown.trim().length > 0,
            )

            return (
              <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_340px]">
                {/* Left column: overview, window, instructions, scoring rules */}
                <div className="space-y-5">
                  <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
                    <CardHeader className="space-y-3">
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge
                          variant={
                            preflight.windowState === "LIVE"
                              ? "default"
                              : "secondary"
                          }
                        >
                          {preflight.windowState}
                        </Badge>
                        {preflight.attemptStatus && (
                          <Badge variant="outline">
                            {preflight.attemptStatus}
                          </Badge>
                        )}
                      </div>
                      <h1 className="font-heading text-2xl font-semibold tracking-tight text-foreground sm:text-3xl">
                        {preflight.title}
                      </h1>
                      {preflight.description && (
                        <p className="text-sm leading-relaxed whitespace-pre-wrap text-muted-foreground">
                          {preflight.description}
                        </p>
                      )}
                    </CardHeader>

                    <CardContent className="pt-0">
                      <div className="grid gap-3 border-t border-border/60 pt-4 text-sm sm:grid-cols-2">
                        <div className="flex items-start gap-2.5 rounded-xl border border-border/60 bg-background/60 p-3">
                          <CalendarClockIcon className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
                          <div>
                            <p className="text-xs font-medium text-muted-foreground">
                              Opens at
                            </p>
                            <p className="mt-0.5 font-medium text-foreground">
                              {formatInTimeZone(
                                preflight.startsAt,
                                browserTimeZone,
                              )}
                            </p>
                          </div>
                        </div>
                        <div className="flex items-start gap-2.5 rounded-xl border border-border/60 bg-background/60 p-3">
                          <CalendarClockIcon className="mt-0.5 size-4 shrink-0 text-muted-foreground" />
                          <div>
                            <p className="text-xs font-medium text-muted-foreground">
                              Closes at
                            </p>
                            <p className="mt-0.5 font-medium text-foreground">
                              {formatInTimeZone(
                                preflight.endsAt,
                                browserTimeZone,
                              )}
                            </p>
                          </div>
                        </div>
                      </div>
                    </CardContent>
                  </Card>

                  {hasInstructions && preflight.instructionsMarkdown && (
                    <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
                      <CardHeader className="pb-3">
                        <CardTitle className="flex items-center gap-2 text-base font-semibold">
                          <FileTextIcon className="size-4 text-primary" />
                          Instructions
                        </CardTitle>
                      </CardHeader>
                      <CardContent className="pt-0">
                        <div className="rounded-xl border border-border/60 bg-background/60 p-4">
                          <MarkdownRenderer
                            content={preflight.instructionsMarkdown}
                          />
                        </div>
                      </CardContent>
                    </Card>
                  )}

                  <Card className="rounded-2xl border-border/70 bg-card/90 shadow-none">
                    <CardHeader className="pb-3">
                      <CardTitle className="flex items-center gap-2 text-base font-semibold">
                        <ScaleIcon className="size-4 text-primary" />
                        Scoring Rules
                      </CardTitle>
                    </CardHeader>
                    <CardContent className="pt-0">
                      <ul className="list-disc space-y-2 pl-5 text-sm leading-relaxed text-foreground/90">
                        <li>
                          Single and multiple choice questions are graded
                          all-or-nothing.
                        </li>
                        <li>
                          Unanswered or cleared questions score 0 marks.
                        </li>
                        <li>
                          An incorrect answer deducts that question&apos;s
                          negative marks (if configured).
                        </li>
                        <li>Total attempt score will not drop below 0.</li>
                      </ul>
                    </CardContent>
                  </Card>
                </div>

                {/* Right column: sticky summary & launch card */}
                <aside className="lg:sticky lg:top-20">
                  <Card className="rounded-2xl border-border/80 bg-card shadow-sm ring-0">
                    <CardHeader className="pb-4">
                      <CardTitle className="text-base font-semibold">
                        Assessment Summary
                      </CardTitle>
                      <CardDescription className="text-xs">
                        All times shown in {browserTimeZone}
                      </CardDescription>
                    </CardHeader>

                    <CardContent className="space-y-5">
                      <dl className="divide-y divide-border/60 rounded-xl border border-border/60 bg-background/60">
                        <div className="flex items-center justify-between px-3.5 py-2.5 text-sm">
                          <dt className="flex items-center gap-2 text-muted-foreground">
                            <ClockIcon className="size-4" />
                            Duration
                          </dt>
                          <dd className="font-semibold tabular-nums">
                            {preflight.durationMinutes} minutes
                          </dd>
                        </div>
                        <div className="flex items-center justify-between px-3.5 py-2.5 text-sm">
                          <dt className="flex items-center gap-2 text-muted-foreground">
                            <ListChecksIcon className="size-4" />
                            Questions
                          </dt>
                          <dd className="font-semibold tabular-nums">
                            {preflight.questionCount}
                          </dd>
                        </div>
                        <div className="flex items-center justify-between px-3.5 py-2.5 text-sm">
                          <dt className="flex items-center gap-2 text-muted-foreground">
                            <TrophyIcon className="size-4" />
                            Total marks
                          </dt>
                          <dd className="font-semibold tabular-nums">
                            {preflight.totalMarks}
                          </dd>
                        </div>
                      </dl>

                      {startError && (
                        <Alert variant="destructive" className="rounded-xl">
                          <AlertCircleIcon />
                          <AlertTitle>Cannot start assessment</AlertTitle>
                          <AlertDescription>{startError}</AlertDescription>
                        </Alert>
                      )}

                      {preflight.canStart ? (
                        <div className="space-y-4">
                          <Separator />
                          <div className="flex items-start gap-2.5 rounded-xl border border-border/70 bg-muted/25 p-3">
                            <Checkbox
                              id={ackCheckboxId}
                              checked={acknowledged}
                              onCheckedChange={(checked) =>
                                setAcknowledgedForId(
                                  checked === true ? assessmentId : null,
                                )
                              }
                              className="mt-0.5"
                            />
                            <label
                              htmlFor={ackCheckboxId}
                              className="cursor-pointer text-xs leading-relaxed font-medium text-foreground select-none"
                            >
                              I have read the instructions and scoring rules
                            </label>
                          </div>

                          <div className="space-y-2">
                            <Button
                              type="button"
                              size="lg"
                              className="w-full gap-2 rounded-xl"
                              disabled={!acknowledged || startMutation.isPending}
                              onClick={() => void handleStart()}
                            >
                              {startMutation.isPending ? (
                                <Loader2Icon className="size-4 animate-spin" />
                              ) : (
                                <PlayIcon className="size-4" />
                              )}
                              Start Assessment
                            </Button>
                            <p className="text-center text-xs text-muted-foreground">
                              Your countdown timer begins as soon as you start.
                            </p>
                          </div>
                        </div>
                      ) : preflight.canResume && preflight.attemptId ? (
                        <div className="space-y-3">
                          <Separator />
                          <p className="text-xs leading-relaxed text-muted-foreground">
                            You have an active attempt in progress. Resume where
                            you left off.
                          </p>
                          <Button
                            type="button"
                            size="lg"
                            className="w-full gap-2 rounded-xl"
                            nativeButton={false}
                            render={
                              <Link
                                to="/attempts/$attemptId"
                                params={{ attemptId: preflight.attemptId }}
                              />
                            }
                          >
                            <PlayIcon className="size-4" />
                            Resume Assessment
                          </Button>
                        </div>
                      ) : (
                        <Alert className="rounded-xl border-border/80 bg-muted/30">
                          <InfoIcon />
                          <AlertTitle>
                            {preflight.attemptStatus
                              ? `Attempt ${preflight.attemptStatus.toLowerCase()}`
                              : preflight.windowState === "UPCOMING"
                                ? "Not open yet"
                                : "Unavailable"}
                          </AlertTitle>
                          <AlertDescription className="space-y-3">
                            <p>
                              {preflight.attemptStatus
                                ? "This attempt is finalized and can no longer be started or resumed."
                                : preflight.windowState === "UPCOMING"
                                  ? "This assessment has not opened yet. Your timer does not start from this page."
                                  : preflight.windowState === "ENDED"
                                    ? "This assessment window has ended."
                                    : "This assessment cannot be started right now."}
                            </p>
                            {preflight.attemptId &&
                              (preflight.attemptStatus === "SUBMITTED" ||
                                preflight.attemptStatus === "EXPIRED" ||
                                preflight.attemptStatus === "STOPPED") && (
                                <Button
                                  type="button"
                                  variant="outline"
                                  size="sm"
                                  className="w-full rounded-xl"
                                  nativeButton={false}
                                  render={
                                    <Link
                                      to="/attempts/$attemptId/review"
                                      params={{ attemptId: preflight.attemptId }}
                                    />
                                  }
                                >
                                  View Status / Review
                                </Button>
                              )}
                          </AlertDescription>
                        </Alert>
                      )}
                    </CardContent>
                  </Card>
                </aside>
              </div>
            )
          })()
        )}
      </main>
    </div>
  )
}
