import { createFileRoute, useNavigate } from "@tanstack/react-router"
import { AlertCircleIcon, ArrowLeftIcon, RefreshCwIcon } from "lucide-react"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Card, CardContent } from "@/components/ui/card"
import { Skeleton } from "@/components/ui/skeleton"
import { McqForm } from "@/features/mcqs/components/mcq-form"
import { useMcqQuery } from "@/features/mcqs/hooks/use-mcqs-queries"
import { useTopicsQuery } from "@/features/topics/hooks/use-topics-queries"
import { parseApiError } from "@/lib/api-error"

export const Route = createFileRoute("/admin/mcqs/$mcqId/edit")({
  component: AdminEditMcqPage,
})

function AdminEditMcqPage() {
  const { mcqId } = Route.useParams()
  const navigate = useNavigate()
  const mcqQuery = useMcqQuery(mcqId)
  const topicsQuery = useTopicsQuery()

  if (mcqQuery.isLoading || topicsQuery.isLoading) {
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

  if (mcqQuery.isError || !mcqQuery.data) {
    const errorMessage = mcqQuery.isError
      ? parseApiError(mcqQuery.error).message
      : "The requested MCQ could not be found."
    return (
      <div className="space-y-4">
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="gap-1.5 rounded-xl"
          onClick={() => void navigate({ to: "/admin/mcqs" })}
        >
          <ArrowLeftIcon className="size-3.5" />
          Back to MCQs
        </Button>

        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>Unable to load MCQ</AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
            <span>{errorMessage}</span>
            <Button
              type="button"
              variant="outline"
              size="xs"
              className="gap-1 rounded-lg bg-background text-foreground"
              onClick={() => void mcqQuery.refetch()}
            >
              <RefreshCwIcon className="size-3" />
              Retry
            </Button>
          </AlertDescription>
        </Alert>
      </div>
    )
  }

  return (
    <McqForm
      mode="edit"
      initialMcq={mcqQuery.data}
      roots={topicsQuery.data?.roots ?? []}
      onReloadLatest={async () => {
        await mcqQuery.refetch()
      }}
      onSuccess={() => navigate({ to: "/admin/mcqs" })}
      onCancel={() => void navigate({ to: "/admin/mcqs" })}
    />
  )
}
