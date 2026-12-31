import { useMemo } from "react"
import { Link, createFileRoute } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  ClockIcon,
  GlobeIcon,
  InfoIcon,
  ListChecksIcon,
  RefreshCwIcon,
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
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import { Skeleton } from "@/components/ui/skeleton"
import { useAttemptPreflightQuery } from "@/features/assessments/hooks/use-assessment-invitations"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"
import { requireAuthBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/attempts/preflight/$assessmentId")({
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: CandidatePreflightPage,
})

export function CandidatePreflightPage() {
  const { assessmentId } = Route.useParams()
  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])
  const preflightQuery = useAttemptPreflightQuery(assessmentId)

  return (
    <main className="mx-auto min-h-screen w-full max-w-3xl space-y-6 px-4 py-10">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <BrandMark layout="horizontal" showTagline={false} size="sm" />
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="gap-1.5 rounded-xl"
          nativeButton={false}
          render={<Link to="/" />}
        >
          <ArrowLeftIcon className="size-3.5" />
          Back to Dashboard
        </Button>
      </div>

      {preflightQuery.isLoading ? (
        <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
          <CardContent className="space-y-4 py-8">
            <Skeleton className="h-8 w-64 rounded-lg" />
            <Skeleton className="h-24 w-full rounded-xl" />
            <Skeleton className="h-44 w-full rounded-xl" />
          </CardContent>
        </Card>
      ) : preflightQuery.isError || !preflightQuery.data ? (
        (() => {
          const parsed = preflightQuery.isError
            ? parseApiError(preflightQuery.error)
            : { status: 404, code: API_ERROR_CODES.RESOURCE_NOT_FOUND, message: "Assessment not found." }
          const isForbidden =
            parsed.status === 403 || parsed.code === API_ERROR_CODES.ACCESS_DENIED
          const isNotFound =
            parsed.status === 404 ||
            parsed.code === API_ERROR_CODES.RESOURCE_NOT_FOUND

          return (
            <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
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
                  render={<Link to="/" />}
                >
                  Return to Dashboard
                </Button>
              </CardContent>
            </Card>
          )
        })()
      ) : (
        (() => {
          const preflight = preflightQuery.data
          return (
            <div className="space-y-6">
              <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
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
                    <Badge variant="outline" className="gap-1 text-xs">
                      <GlobeIcon className="size-3" />
                      {browserTimeZone}
                    </Badge>
                  </div>
                  <CardTitle className="text-2xl tracking-tight">
                    {preflight.title}
                  </CardTitle>
                  {preflight.description && (
                    <CardDescription className="text-sm whitespace-pre-wrap text-foreground/85">
                      {preflight.description}
                    </CardDescription>
                  )}
                </CardHeader>

                <CardContent className="space-y-5">
                  <div className="grid gap-3 sm:grid-cols-3">
                    <div className="rounded-xl border border-border/70 bg-background/60 p-3.5">
                      <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                        <ClockIcon className="size-3.5" />
                        Duration
                      </p>
                      <p className="mt-1 text-base font-semibold tabular-nums">
                        {preflight.durationMinutes} minutes
                      </p>
                    </div>
                    <div className="rounded-xl border border-border/70 bg-background/60 p-3.5">
                      <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                        <ListChecksIcon className="size-3.5" />
                        Questions
                      </p>
                      <p className="mt-1 text-base font-semibold tabular-nums">
                        {preflight.questionCount}
                      </p>
                    </div>
                    <div className="rounded-xl border border-border/70 bg-background/60 p-3.5">
                      <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
                        <TrophyIcon className="size-3.5" />
                        Total marks
                      </p>
                      <p className="mt-1 text-base font-semibold tabular-nums">
                        {preflight.totalMarks}
                      </p>
                    </div>
                  </div>

                  <div className="grid gap-3 text-sm sm:grid-cols-2">
                    <div className="rounded-xl border border-border/70 bg-background/60 p-3">
                      <p className="text-xs font-medium text-muted-foreground">
                        Opens at
                      </p>
                      <p className="mt-0.5 font-medium text-foreground">
                        {formatInTimeZone(preflight.startsAt, browserTimeZone)}
                      </p>
                    </div>
                    <div className="rounded-xl border border-border/70 bg-background/60 p-3">
                      <p className="text-xs font-medium text-muted-foreground">
                        Closes at
                      </p>
                      <p className="mt-0.5 font-medium text-foreground">
                        {formatInTimeZone(preflight.endsAt, browserTimeZone)}
                      </p>
                    </div>
                  </div>

                  {preflight.instructionsMarkdown &&
                    preflight.instructionsMarkdown.trim().length > 0 && (
                      <div className="space-y-2">
                        <h2 className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                          Instructions
                        </h2>
                        <div className="rounded-2xl border border-border/70 bg-muted/20 p-4">
                          <MarkdownRenderer
                            content={preflight.instructionsMarkdown}
                          />
                        </div>
                      </div>
                    )}

                  <Alert className="rounded-2xl border-border/80 bg-muted/30">
                    <InfoIcon />
                    <AlertTitle>Preflight preview</AlertTitle>
                    <AlertDescription>
                      {preflight.windowState === "UPCOMING"
                        ? "This assessment has not opened yet. Your timer does not start from this page."
                        : preflight.windowState === "ENDED"
                          ? "This assessment window has ended."
                          : "Opening this page does not start your timer. Taking attempts will be enabled in the next step."}
                    </AlertDescription>
                  </Alert>
                </CardContent>
              </Card>
            </div>
          )
        })()
      )}
    </main>
  )
}
