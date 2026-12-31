import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import {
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
