import { createFileRoute, useNavigate } from "@tanstack/react-router"
import { AlertCircleIcon, ArrowLeftIcon, RefreshCwIcon } from "lucide-react"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Card, CardContent } from "@/components/ui/card"
import { Skeleton } from "@/components/ui/skeleton"
import { AssessmentForm } from "@/features/assessments/components/assessment-form"
import { AssessmentReadonlyView } from "@/features/assessments/components/assessment-readonly-view"
import { useAssessmentQuery } from "@/features/assessments/hooks/use-assessments-queries"
import { parseApiError } from "@/lib/api-error"

export const Route = createFileRoute("/admin/assessments/$assessmentId")({
  component: AdminAssessmentDetailPage,
})

function AdminAssessmentDetailPage() {
  const { assessmentId } = Route.useParams()
  const navigate = useNavigate()
  const assessmentQuery = useAssessmentQuery(assessmentId)

  if (assessmentQuery.isLoading) {
    return (
      <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
        <CardContent className="space-y-4 py-8">
          <Skeleton className="h-8 w-56 rounded-lg" />
          <Skeleton className="h-44 w-full rounded-xl" />
          <Skeleton className="h-64 w-full rounded-xl" />
        </CardContent>
      </Card>
    )
  }

  if (assessmentQuery.isError || !assessmentQuery.data) {
    const errorMessage = assessmentQuery.isError
      ? parseApiError(assessmentQuery.error).message
      : "The requested assessment could not be found."
    return (
      <div className="space-y-4">
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="gap-1.5 rounded-xl"
          onClick={() => void navigate({ to: "/admin/assessments" })}
        >
          <ArrowLeftIcon className="size-3.5" />
          Back to Assessments
        </Button>

        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>Unable to load assessment</AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
            <span>{errorMessage}</span>
            <Button
              type="button"
              variant="outline"
              size="xs"
              className="gap-1 rounded-lg bg-background text-foreground"
              onClick={() => void assessmentQuery.refetch()}
            >
              <RefreshCwIcon className="size-3" />
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      </div>
    )
  }

  const assessment = assessmentQuery.data
  if (assessment.status === "DRAFT") {
    return (
      <AssessmentForm
        mode="edit"
        initialAssessment={assessment}
        onReloadLatest={async () => {
          await assessmentQuery.refetch()
        }}
        onCancel={() => void navigate({ to: "/admin/assessments" })}
      />
    )
  }

  return (
    <AssessmentReadonlyView
      assessment={assessment}
      onBack={() => void navigate({ to: "/admin/assessments" })}
      onReloadLatest={async () => {
        await assessmentQuery.refetch()
      }}
    />
  )
}
