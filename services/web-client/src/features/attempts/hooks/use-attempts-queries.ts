import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import {
  getAttemptReviewApi,
  getAttemptStatusApi,
  listCandidateAssessmentsApi,
  resumeAttemptApi,
  startAttemptApi,
} from "@/features/attempts/api/attempts-api"
import { queryKeys } from "@/lib/query-keys"

export function useCandidateAssessmentsQuery(page: number, size: number) {
  return useQuery({
    queryKey: queryKeys.attempts.list({ page, size }),
    queryFn: () => listCandidateAssessmentsApi(page, size),
    placeholderData: keepPreviousData,
  })
}

export function useStartAttemptMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (assessmentId: string) => {
      const session = await startAttemptApi(assessmentId)
      await Promise.all([
        queryClient.invalidateQueries({
          queryKey: queryKeys.attempts.root,
        }),
      ])
      return session
    },
  })
}

export function useResumeAttemptMutation() {
  return useMutation({
    mutationFn: (attemptId: string) => resumeAttemptApi(attemptId),
  })
}

export function useAttemptStatusQuery(attemptId: string) {
  return useQuery({
    queryKey: queryKeys.attempts.status(attemptId),
    queryFn: () => getAttemptStatusApi(attemptId),
    enabled: Boolean(attemptId),
  })
}

export function useAttemptReviewQuery(attemptId: string, enabled = true) {
  return useQuery({
    queryKey: ["attempts", "review", attemptId] as const,
    queryFn: () => getAttemptReviewApi(attemptId),
    enabled: enabled && Boolean(attemptId),
    retry: false,
  })
}
