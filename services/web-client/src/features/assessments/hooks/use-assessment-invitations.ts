import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import {
  getAttemptPreflightApi,
  inviteCandidatesApi,
  listAssessmentInvitationsApi,
  resendAllUnsentInvitationsApi,
  resendInvitationApi,
  revokeInvitationApi,
} from "@/features/assessments/api/assessment-invitations-api"
import type {
  BatchInviteInput,
  ListInvitationsParams,
} from "@/features/assessments/types/invitation"
import { queryKeys } from "@/lib/query-keys"

export const DEFAULT_INVITATION_POLL_MS = 3000

export function useAssessmentInvitationsQuery(
  assessmentId: string | null,
  params: ListInvitationsParams,
  options?: {
    isPublished?: boolean
    enabled?: boolean
    pollIntervalMs?: number
  },
) {
  const isPublished = options?.isPublished ?? false
  const enabled = options?.enabled ?? true
  const pollIntervalMs = options?.pollIntervalMs ?? DEFAULT_INVITATION_POLL_MS

  const normalizedKey = {
    page: params.page,
    size: params.size,
    status: params.status ?? "ALL",
    deliveryStatus: params.deliveryStatus ?? "",
    search: params.search?.trim() || "",
  }

  return useQuery({
    queryKey: queryKeys.assessments.invitations(
      assessmentId ?? "",
      normalizedKey,
    ),
    queryFn: () => listAssessmentInvitationsApi(assessmentId!, params),
    placeholderData: keepPreviousData,
    enabled: enabled && Boolean(assessmentId),
    refetchInterval: (query) => {
      if (!isPublished) {
        return false
      }
      const pendingCount = query.state.data?.pendingCount ?? 0
      return pendingCount > 0 ? pollIntervalMs : false
    },
  })
}

export function useInviteCandidatesMutation(assessmentId: string) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: BatchInviteInput) => {
      const result = await inviteCandidatesApi(assessmentId, input)
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.invitationsRoot(assessmentId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.detail(assessmentId),
        }),
      ])
      return result
    },
  })
}

export function useResendInvitationMutation(assessmentId: string) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (invitationId: string) => {
      const updated = await resendInvitationApi(assessmentId, invitationId)
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.invitationsRoot(assessmentId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.detail(assessmentId),
        }),
      ])
      return updated
    },
  })
}

export function useResendAllUnsentMutation(assessmentId: string) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async () => {
      const result = await resendAllUnsentInvitationsApi(assessmentId)
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.invitationsRoot(assessmentId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.detail(assessmentId),
        }),
      ])
      return result
    },
  })
}

export function useRevokeInvitationMutation(assessmentId: string) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (invitationId: string) => {
      await revokeInvitationApi(assessmentId, invitationId)
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.invitationsRoot(assessmentId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.detail(assessmentId),
        }),
      ])
    },
  })
}

export function useAttemptPreflightQuery(
  assessmentId: string | null,
  enabled = true,
) {
  return useQuery({
    queryKey: queryKeys.attempts.preflight(assessmentId ?? ""),
    queryFn: () => getAttemptPreflightApi(assessmentId!),
    enabled: enabled && Boolean(assessmentId),
    retry: false,
  })
}
