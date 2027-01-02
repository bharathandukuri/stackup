import type {
  AssessmentActionInput,
  AssessmentDetail,
  AssessmentPage,
  CreateAssessmentInput,
  ListAssessmentsParams,
  ReplaceAssessmentQuestionsInput,
  UpdateAssessmentInput,
} from "@/features/assessments/types/assessment"
import apiClient from "@/lib/api-client"

export async function listAssessmentsApi(
  params: ListAssessmentsParams,
): Promise<AssessmentPage> {
  const queryParams: Record<string, unknown> = {
    page: params.page,
    size: params.size,
    sortBy: params.sortBy ?? "createdAt",
    sortDir: params.sortDir ?? "desc",
  }

  if (params.search && params.search.trim().length > 0) {
    queryParams.search = params.search.trim()
  }
  if (params.status) {
    queryParams.status = params.status
  }
  if (params.windowState) {
    queryParams.windowState = params.windowState
  }

  const { data } = await apiClient.get<AssessmentPage>("/assessments", {
    params: queryParams,
  })
  return data
}

export async function getAssessmentApi(
  assessmentId: string,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.get<AssessmentDetail>(
    `/assessments/${assessmentId}`,
  )
  return data
}

export async function createAssessmentApi(
  input: CreateAssessmentInput,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.post<AssessmentDetail>("/assessments", {
    title: input.title,
    description: input.description ?? null,
    instructionsMarkdown: input.instructionsMarkdown ?? null,
    durationMinutes: input.durationMinutes,
    startsAt: input.startsAt ?? null,
    endsAt: input.endsAt ?? null,
    resultReleasePolicy: input.resultReleasePolicy ?? "AFTER_WINDOW_ENDS",
    resultsReleaseAt:
      input.resultReleasePolicy === "SCHEDULED_AT"
        ? (input.resultsReleaseAt ?? null)
        : null,
  })
  return data
}

export async function updateAssessmentApi(
  assessmentId: string,
  input: UpdateAssessmentInput,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.put<AssessmentDetail>(
    `/assessments/${assessmentId}`,
    {
      title: input.title,
      description: input.description ?? null,
      instructionsMarkdown: input.instructionsMarkdown ?? null,
      durationMinutes: input.durationMinutes,
      startsAt: input.startsAt ?? null,
      endsAt: input.endsAt ?? null,
      resultReleasePolicy: input.resultReleasePolicy ?? "AFTER_WINDOW_ENDS",
      resultsReleaseAt:
        input.resultReleasePolicy === "SCHEDULED_AT"
          ? (input.resultsReleaseAt ?? null)
          : null,
      lockVersion: input.lockVersion,
    },
  )
  return data
}

export async function replaceAssessmentQuestionsApi(
  assessmentId: string,
  input: ReplaceAssessmentQuestionsInput,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.put<AssessmentDetail>(
    `/assessments/${assessmentId}/questions`,
    input,
  )
  return data
}

export async function publishAssessmentApi(
  assessmentId: string,
  input: AssessmentActionInput,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.post<AssessmentDetail>(
    `/assessments/${assessmentId}/publish`,
    input,
  )
  return data
}

export async function unpublishAssessmentApi(
  assessmentId: string,
  input: AssessmentActionInput,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.post<AssessmentDetail>(
    `/assessments/${assessmentId}/unpublish`,
    input,
  )
  return data
}

export async function archiveAssessmentApi(
  assessmentId: string,
  input: AssessmentActionInput,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.post<AssessmentDetail>(
    `/assessments/${assessmentId}/archive`,
    input,
  )
  return data
}

export async function releaseResultsNowApi(
  assessmentId: string,
  input: AssessmentActionInput,
): Promise<AssessmentDetail> {
  const { data } = await apiClient.post<AssessmentDetail>(
    `/assessments/${assessmentId}/release-results`,
    input,
  )
  return data
}

export async function deleteAssessmentApi(assessmentId: string): Promise<void> {
  await apiClient.delete(`/assessments/${assessmentId}`)
}
