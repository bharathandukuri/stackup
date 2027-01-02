import { useMemo, useState } from "react"
import { Link, createFileRoute } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  ArrowRightIcon,
  ClipboardCheckIcon,
  ClockIcon,
  GlobeIcon,
  PlayIcon,
  RefreshCwIcon,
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
import { Skeleton } from "@/components/ui/skeleton"
import {
  formatInTimeZone,
  getLocalTimeZone,
} from "@/features/assessments/utils/assessment-schedule"
import { useCandidateAssessmentsQuery } from "@/features/attempts/hooks/use-attempts-queries"
import { parseApiError } from "@/lib/api-error"
import { requireAuthBeforeLoad } from "@/lib/route-guards"

export const Route = createFileRoute("/attempts/")({
  beforeLoad: ({ context, location }) =>
    requireAuthBeforeLoad(context.queryClient, location),
  component: CandidateAssessmentsPage,
})

const PAGE_SIZE = 10

export function CandidateAssessmentsPage() {
  const [page, setPage] = useState(0)
  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])
  const listQuery = useCandidateAssessmentsQuery(page, PAGE_SIZE)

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
            render={<Link to="/" />}
          >
            <ArrowLeftIcon className="size-3.5" />
            Dashboard
          </Button>
        </div>
      </div>

      <div className="space-y-1">
        <h1 className="text-2xl font-semibold tracking-tight">
          Invited Assessments
        </h1>
        <p className="text-sm text-muted-foreground">
          Review your scheduled assessments, check instructions, and launch or
          resume active attempts.
        </p>
      </div>

      {listQuery.isLoading ? (
        <div className="space-y-3">
          {Array.from({ length: 3 }).map((_, idx) => (
            <Skeleton key={idx} className="h-32 w-full rounded-2xl" />
          ))}
        </div>
      ) : listQuery.isError ? (
        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>Unable to load invited assessments</AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-3">
            <span>{parseApiError(listQuery.error).message}</span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="gap-1.5 rounded-xl"
              onClick={() => void listQuery.refetch()}
            >
              <RefreshCwIcon className="size-3.5" />
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      ) : !listQuery.data || listQuery.data.items.length === 0 ? (
        <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
          <CardContent className="flex flex-col items-center gap-3 py-12 text-center">
            <div className="flex size-12 items-center justify-center rounded-2xl bg-muted text-muted-foreground">
              <ClipboardCheckIcon className="size-6" />
            </div>
            <div className="space-y-1">
              <p className="font-medium">No invited assessments</p>
              <p className="text-sm text-muted-foreground">
                When an administrator invites you to an assessment, it will
                appear here.
              </p>
            </div>
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-4">
          {listQuery.data.items.map((item) => (
            <Card
              key={item.assessmentId}
              className="rounded-2xl border-border/70 bg-card/85 shadow-none"
            >
              <CardHeader className="pb-3">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="space-y-1.5">
                    <div className="flex flex-wrap items-center gap-2">
                      <Badge
                        variant={
                          item.windowState === "LIVE" ? "default" : "secondary"
                        }
                      >
                        {item.windowState}
                      </Badge>
                      {item.attemptStatus && (
                        <Badge variant="outline">{item.attemptStatus}</Badge>
                      )}
                    </div>
                    <CardTitle className="text-lg">{item.title}</CardTitle>
                    {item.description && (
                      <CardDescription className="line-clamp-2 text-sm">
                        {item.description}
                      </CardDescription>
                    )}
                  </div>

                  <div className="flex shrink-0 items-center gap-2">
                    {item.canResume && item.attemptId ? (
                      <Button
                        type="button"
                        size="sm"
                        className="gap-1.5 rounded-xl"
                        nativeButton={false}
                        render={
                          <Link
                            to="/attempts/$attemptId"
                            params={{ attemptId: item.attemptId }}
                          />
                        }
                      >
                        <PlayIcon className="size-3.5" />
                        Resume
                      </Button>
                    ) : item.attemptId &&
                      (item.attemptStatus === "SUBMITTED" ||
                        item.attemptStatus === "EXPIRED" ||
                        item.attemptStatus === "STOPPED") ? (
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        className="gap-1.5 rounded-xl"
                        nativeButton={false}
                        render={
                          <Link
                            to="/attempts/$attemptId/review"
                            params={{ attemptId: item.attemptId }}
                          />
                        }
                      >
                        {item.resultsReleased ? "View Results" : "View Submission"}
                        <ArrowRightIcon className="size-3.5" />
                      </Button>
                    ) : (
                      <Button
                        type="button"
                        variant={item.canStart ? "default" : "outline"}
                        size="sm"
                        className="gap-1.5 rounded-xl"
                        nativeButton={false}
                        render={
                          <Link
                            to="/attempts/preflight/$assessmentId"
                            params={{ assessmentId: item.assessmentId }}
                          />
                        }
                      >
                        {item.canStart ? "Open & Start" : "View Details"}
                        <ArrowRightIcon className="size-3.5" />
                      </Button>
                    )}
                  </div>
                </div>
              </CardHeader>

              <CardContent className="flex flex-wrap items-center gap-x-6 gap-y-2 border-t border-border/60 pt-3 text-xs text-muted-foreground">
                <span className="flex items-center gap-1.5">
                  <ClockIcon className="size-3.5" />
                  {item.durationMinutes} minutes
                </span>
                <span>
                  Opens: {formatInTimeZone(item.startsAt, browserTimeZone)}
                </span>
                <span>
                  Closes: {formatInTimeZone(item.endsAt, browserTimeZone)}
                </span>
              </CardContent>
            </Card>
          ))}

          {listQuery.data.totalPages > 1 && (
            <div className="flex items-center justify-between pt-2 text-sm">
              <span className="text-muted-foreground">
                Page {listQuery.data.page + 1} of {listQuery.data.totalPages} (
                {listQuery.data.totalElements} total)
              </span>
              <div className="flex items-center gap-2">
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="rounded-xl"
                  disabled={!listQuery.data.hasPrevious}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Previous
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="rounded-xl"
                  disabled={!listQuery.data.hasNext}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Next
                </Button>
              </div>
            </div>
          )}
        </div>
      )}
    </main>
  )
}
