import type {
  AdminAttemptActionResult,
  AdminAttemptDetail,
  AdminAttemptPage,
  ListAdminAttemptsParams,
  StopAssessmentResult,
} from "@/features/assessments/types/admin-attempt"
import apiClient from "@/lib/api-client"

export async function listAssessmentAttemptsApi(
  assessmentId: string,
  params: ListAdminAttemptsParams,
): Promise<AdminAttemptPage> {
  const queryParams: Record<string, unknown> = {
    page: params.page,
    size: params.size,
  }
  if (params.status && params.status !== "ALL") {
    queryParams.status = params.status
  }
  if (params.search && params.search.trim().length > 0) {
    queryParams.search = params.search.trim()
  }

  const { data } = await apiClient.get<AdminAttemptPage>(
    `/assessments/${assessmentId}/attempts`,
    { params: queryParams },
  )
  return data
}

export async function getAdminAttemptDetailApi(
  assessmentId: string,
  attemptId: string,
): Promise<AdminAttemptDetail> {
  const { data } = await apiClient.get<AdminAttemptDetail>(
    `/assessments/${assessmentId}/attempts/${attemptId}`,
  )
  return data
}

export async function stopAssessmentApi(
  assessmentId: string,
  lockVersion: number,
): Promise<StopAssessmentResult> {
  const { data } = await apiClient.post<StopAssessmentResult>(
    `/assessments/${assessmentId}/stop`,
    { lockVersion },
  )
  return data
}

export async function removeCandidateAttemptApi(
  assessmentId: string,
  attemptId: string,
  reason: string,
): Promise<AdminAttemptActionResult> {
  const { data } = await apiClient.post<AdminAttemptActionResult>(
    `/assessments/${assessmentId}/attempts/${attemptId}/remove`,
    { reason },
  )
  return data
}

export async function resetCandidateAttemptApi(
  assessmentId: string,
  attemptId: string,
): Promise<AdminAttemptActionResult> {
  const { data } = await apiClient.post<AdminAttemptActionResult>(
    `/assessments/${assessmentId}/attempts/${attemptId}/reset`,
  )
  return data
}

export async function exportAssessmentAttemptsCsvApi(
  assessmentId: string,
  params: { status?: ListAdminAttemptsParams["status"]; search?: string },
): Promise<Blob> {
  const queryParams: Record<string, unknown> = {}
  if (params.status && params.status !== "ALL") {
    queryParams.status = params.status
  }
  if (params.search && params.search.trim().length > 0) {
    queryParams.search = params.search.trim()
  }

  const { data } = await apiClient.get<Blob>(
    `/assessments/${assessmentId}/attempts/export`,
    {
      params: queryParams,
      responseType: "blob",
    },
  )
  return data
}
