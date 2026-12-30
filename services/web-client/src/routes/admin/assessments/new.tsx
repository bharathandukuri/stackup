import { createFileRoute, useNavigate } from "@tanstack/react-router"
import { AssessmentForm } from "@/features/assessments/components/assessment-form"

export const Route = createFileRoute("/admin/assessments/new")({
  component: AdminNewAssessmentPage,
})

function AdminNewAssessmentPage() {
  const navigate = useNavigate()

  return (
    <AssessmentForm
      mode="create"
      onSuccess={(saved) =>
        navigate({
          to: "/admin/assessments/$assessmentId",
          params: { assessmentId: saved.id },
        })
      }
      onCancel={() => void navigate({ to: "/admin/assessments" })}
    />
  )
}
