import type {
  AttemptReviewResponse,
  AttemptSessionResponse,
  AttemptStatusResponse,
  AttemptSubmitResponse,
  CandidateAssessmentPage,
  SaveAnswerRequest,
  SaveAnswerResult,
} from "@/features/attempts/types/attempt"
import apiClient from "@/lib/api-client"

export async function listCandidateAssessmentsApi(
  page: number,
  size: number,
): Promise<CandidateAssessmentPage> {
  const { data } = await apiClient.get<CandidateAssessmentPage>("/attempts", {
    params: { page, size },
  })
  return data
}

export async function startAttemptApi(
  assessmentId: string,
): Promise<AttemptSessionResponse> {
  const { data } = await apiClient.post<AttemptSessionResponse>("/attempts", {
    assessmentId,
  })
  return data
}

export async function resumeAttemptApi(
  attemptId: string,
): Promise<AttemptSessionResponse> {
  const { data } = await apiClient.post<AttemptSessionResponse>(
    `/attempts/${attemptId}/resume`,
  )
  return data
}

export async function saveAnswerApi(
  attemptId: string,
  questionSnapshotId: string,
  payload: SaveAnswerRequest,
): Promise<SaveAnswerResult> {
  const { data } = await apiClient.put<SaveAnswerResult>(
    `/attempts/${attemptId}/answers/${questionSnapshotId}`,
    payload,
  )
  return data
}

export async function submitAttemptApi(
  attemptId: string,
  sessionId: string,
): Promise<AttemptSubmitResponse> {
  const { data } = await apiClient.post<AttemptSubmitResponse>(
    `/attempts/${attemptId}/submit`,
    { sessionId },
  )
  return data
}

export async function getAttemptStatusApi(
  attemptId: string,
): Promise<AttemptStatusResponse> {
  const { data } = await apiClient.get<AttemptStatusResponse>(
    `/attempts/${attemptId}`,
  )
  return data
}

export async function getAttemptReviewApi(
  attemptId: string,
): Promise<AttemptReviewResponse> {
  const { data } = await apiClient.get<AttemptReviewResponse>(
    `/attempts/${attemptId}/review`,
  )
  return data
}
