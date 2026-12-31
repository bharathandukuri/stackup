import type {
  AssessmentInvitationItem,
  AssessmentInvitationPage,
  BatchInviteInput,
  BatchInviteResponse,
  CandidatePreflightDetail,
  ListInvitationsParams,
  ResendUnsentResponse,
} from "@/features/assessments/types/invitation"
import apiClient from "@/lib/api-client"

export async function listAssessmentInvitationsApi(
  assessmentId: string,
  params: ListInvitationsParams,
): Promise<AssessmentInvitationPage> {
  const queryParams: Record<string, unknown> = {
    page: params.page,
    size: params.size,
    status: params.status ?? "ALL",
  }

  if (params.deliveryStatus) {
    queryParams.deliveryStatus = params.deliveryStatus
  }
  if (params.search && params.search.trim().length > 0) {
    queryParams.search = params.search.trim()
  }

  const { data } = await apiClient.get<AssessmentInvitationPage>(
    `/assessments/${assessmentId}/invitations`,
    { params: queryParams },
  )
  return data
}

export async function inviteCandidatesApi(
  assessmentId: string,
  input: BatchInviteInput,
): Promise<BatchInviteResponse> {
  const { data } = await apiClient.post<BatchInviteResponse>(
    `/assessments/${assessmentId}/invitations`,
    input,
  )
  return data
}

export async function resendInvitationApi(
  assessmentId: string,
  invitationId: string,
): Promise<AssessmentInvitationItem> {
  const { data } = await apiClient.post<AssessmentInvitationItem>(
    `/assessments/${assessmentId}/invitations/${invitationId}/resend`,
  )
  return data
}

export async function resendAllUnsentInvitationsApi(
  assessmentId: string,
): Promise<ResendUnsentResponse> {
  const { data } = await apiClient.post<ResendUnsentResponse>(
    `/assessments/${assessmentId}/invitations/resend-unsent`,
  )
  return data
}

export async function revokeInvitationApi(
  assessmentId: string,
  invitationId: string,
): Promise<void> {
  await apiClient.delete(
    `/assessments/${assessmentId}/invitations/${invitationId}`,
  )
}

export async function getAttemptPreflightApi(
  assessmentId: string,
): Promise<CandidatePreflightDetail> {
  const { data } = await apiClient.get<CandidatePreflightDetail>(
    `/attempts/assessments/${assessmentId}/preflight`,
  )
  return data
}
