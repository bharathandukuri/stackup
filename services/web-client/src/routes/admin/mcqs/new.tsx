import { createFileRoute, useNavigate } from "@tanstack/react-router"
import { z } from "zod"
import { Card, CardContent } from "@/components/ui/card"
import { Skeleton } from "@/components/ui/skeleton"
import { McqForm } from "@/features/mcqs/components/mcq-form"
import { useTopicsQuery } from "@/features/topics/hooks/use-topics-queries"

const newMcqSearchSchema = z.object({
  topicId: z.string().optional(),
})

export const Route = createFileRoute("/admin/mcqs/new")({
  validateSearch: newMcqSearchSchema,
  component: AdminCreateMcqPage,
})

function AdminCreateMcqPage() {
  const navigate = useNavigate()
  const { topicId } = Route.useSearch()
  const topicsQuery = useTopicsQuery()

  if (topicsQuery.isLoading) {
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

  return (
    <McqForm
      mode="create"
      initialTopicId={topicId}
      roots={topicsQuery.data?.roots ?? []}
      onSuccess={() => navigate({ to: "/admin/mcqs" })}
      onCancel={() => void navigate({ to: "/admin/mcqs" })}
    />
  )
}
