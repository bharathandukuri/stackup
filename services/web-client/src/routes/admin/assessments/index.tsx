import { useCallback, useMemo, useState } from "react"
import { createFileRoute, useNavigate } from "@tanstack/react-router"
import { GlobeIcon, PlusIcon } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { AssessmentListPanel } from "@/features/assessments/components/assessment-list-panel"
import { getLocalTimeZone } from "@/features/assessments/utils/assessment-schedule"
import {
  cleanAssessmentsSearchParams,
  type AssessmentsSearchParams,
} from "@/features/assessments/utils/assessment-search"

export const Route = createFileRoute("/admin/assessments/")({
  validateSearch: (search: Record<string, unknown>): AssessmentsSearchParams =>
    cleanAssessmentsSearchParams(search),
  component: AdminAssessmentsPage,
})

function AdminAssessmentsPage() {
  const navigate = useNavigate({ from: "/admin/assessments/" })
  const urlSearch = Route.useSearch()
  const [totalElements, setTotalElements] = useState<number | undefined>(
    undefined,
  )
  const localTimeZone = useMemo(() => getLocalTimeZone(), [])

  const applySearchPatch = useCallback(
    (patch: Partial<AssessmentsSearchParams>, replace = false) => {
      void navigate({
        search: (prev) => cleanAssessmentsSearchParams({ ...prev, ...patch }),
        replace,
      })
    },
    [navigate],
  )

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="flex flex-col gap-1">
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight">
              Assessments
            </h1>
            {typeof totalElements === "number" && (
              <Badge
                variant="secondary"
                className="text-xs font-medium tabular-nums"
              >
                {totalElements}{" "}
                {totalElements === 1 ? "assessment" : "assessments"}
              </Badge>
            )}
            <Badge
              variant="outline"
              className="gap-1 text-xs font-normal text-muted-foreground"
            >
              <GlobeIcon className="size-3" />
              {localTimeZone}
            </Badge>
          </div>
          <p className="text-sm text-muted-foreground">
            Filter scheduled assessments, manage publishing lifecycle, and
            inspect frozen snapshots. Creating and editing assessments will be
            enabled in the next step.
          </p>
        </div>

        <Button
          type="button"
          size="sm"
          disabled
          title="Assessment editor will be enabled in the next step"
          className="gap-1.5 rounded-xl"
        >
          <PlusIcon className="size-4" />
          New Assessment
        </Button>
      </div>

      <AssessmentListPanel
        searchParams={urlSearch}
        onSearchPatch={applySearchPatch}
        onTotalElementsChange={setTotalElements}
      />
    </div>
  )
}
