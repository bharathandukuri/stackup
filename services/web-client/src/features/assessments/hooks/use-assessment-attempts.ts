import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import {
  getAdminAttemptDetailApi,
  listAssessmentAttemptsApi,
  removeCandidateAttemptApi,
  resetCandidateAttemptApi,
  stopAssessmentApi,
} from "@/features/assessments/api/assessment-attempts-api"
import type { ListAdminAttemptsParams } from "@/features/assessments/types/admin-attempt"
import { queryKeys } from "@/lib/query-keys"

export function useAssessmentAttemptsQuery(
  assessmentId: string | null,
  params: ListAdminAttemptsParams,
  options?: { enabled?: boolean },
) {
  const normalizedKey = {
    page: params.page,
    size: params.size,
    status: params.status ?? "ALL",
    search: params.search?.trim() || "",
  }

  return useQuery({
    queryKey: queryKeys.assessments.attempts(assessmentId ?? "", normalizedKey),
    queryFn: () => listAssessmentAttemptsApi(assessmentId!, params),
    placeholderData: keepPreviousData,
    enabled: (options?.enabled ?? true) && Boolean(assessmentId),
  })
}

export function useAdminAttemptDetailQuery(
  assessmentId: string | null,
  attemptId: string | null,
) {
  return useQuery({
    queryKey: queryKeys.assessments.attemptDetail(
      assessmentId ?? "",
      attemptId ?? "",
    ),
    queryFn: () => getAdminAttemptDetailApi(assessmentId!, attemptId!),
    enabled: Boolean(assessmentId && attemptId),
  })
}

export function useStopAssessmentMutation(assessmentId: string) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (lockVersion: number) => {
      const result = await stopAssessmentApi(assessmentId, lockVersion)
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.attemptsRoot(assessmentId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.detail(assessmentId),
        }),
      ])
      return result
    },
  })
}

export function useRemoveCandidateAttemptMutation(assessmentId: string) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: { attemptId: string; reason: string }) => {
      const result = await removeCandidateAttemptApi(
        assessmentId,
        input.attemptId,
        input.reason,
      )
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.attemptsRoot(assessmentId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.detail(assessmentId),
        }),
      ])
      return result
    },
  })
}

export function useResetCandidateAttemptMutation(assessmentId: string) {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (attemptId: string) => {
      const result = await resetCandidateAttemptApi(assessmentId, attemptId)
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.attemptsRoot(assessmentId),
        }),
        queryClient.invalidateQueries({
          queryKey: queryKeys.assessments.detail(assessmentId),
        }),
      ])
      return result
    },
  })
}
