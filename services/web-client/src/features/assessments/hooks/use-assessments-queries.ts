import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import {
  archiveAssessmentApi,
  createAssessmentApi,
  deleteAssessmentApi,
  getAssessmentApi,
  listAssessmentsApi,
  publishAssessmentApi,
  releaseResultsNowApi,
  replaceAssessmentQuestionsApi,
  unpublishAssessmentApi,
  updateAssessmentApi,
} from "@/features/assessments/api/assessments-api"
import type {
  AssessmentActionInput,
  CreateAssessmentInput,
  ListAssessmentsParams,
  ReplaceAssessmentQuestionsInput,
  UpdateAssessmentInput,
} from "@/features/assessments/types/assessment"
import { queryKeys } from "@/lib/query-keys"

export function useAssessmentsQuery(
  params: ListAssessmentsParams,
  enabled = true,
) {
  const normalizedKey = {
    page: params.page,
    size: params.size,
    search: params.search?.trim() || "",
    status: params.status ?? "",
    windowState: params.windowState ?? "",
    sortBy: params.sortBy ?? "createdAt",
    sortDir: params.sortDir ?? "desc",
  }

  return useQuery({
    queryKey: queryKeys.assessments.list(normalizedKey),
    queryFn: () => listAssessmentsApi(params),
    placeholderData: keepPreviousData,
    enabled,
  })
}

export function useAssessmentQuery(
  assessmentId: string | null,
  enabled = true,
) {
  return useQuery({
    queryKey: queryKeys.assessments.detail(assessmentId ?? ""),
    queryFn: () => getAssessmentApi(assessmentId!),
    enabled: enabled && Boolean(assessmentId),
  })
}

export function useCreateAssessmentMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: CreateAssessmentInput) => {
      const created = await createAssessmentApi(input)
      queryClient.setQueryData(
        queryKeys.assessments.detail(created.id),
        created,
      )
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
      return created
    },
  })
}

export function useUpdateAssessmentMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      assessmentId,
      input,
    }: {
      assessmentId: string
      input: UpdateAssessmentInput
    }) => {
      const updated = await updateAssessmentApi(assessmentId, input)
      queryClient.setQueryData(
        queryKeys.assessments.detail(updated.id),
        updated,
      )
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
      return updated
    },
  })
}

export function useReplaceAssessmentQuestionsMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      assessmentId,
      input,
    }: {
      assessmentId: string
      input: ReplaceAssessmentQuestionsInput
    }) => {
      const updated = await replaceAssessmentQuestionsApi(assessmentId, input)
      queryClient.setQueryData(
        queryKeys.assessments.detail(updated.id),
        updated,
      )
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
      return updated
    },
  })
}

export function usePublishAssessmentMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      assessmentId,
      input,
    }: {
      assessmentId: string
      input: AssessmentActionInput
    }) => {
      const updated = await publishAssessmentApi(assessmentId, input)
      queryClient.setQueryData(
        queryKeys.assessments.detail(updated.id),
        updated,
      )
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
      return updated
    },
  })
}

export function useUnpublishAssessmentMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      assessmentId,
      input,
    }: {
      assessmentId: string
      input: AssessmentActionInput
    }) => {
      const updated = await unpublishAssessmentApi(assessmentId, input)
      queryClient.setQueryData(
        queryKeys.assessments.detail(updated.id),
        updated,
      )
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
      return updated
    },
  })
}

export function useArchiveAssessmentMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      assessmentId,
      input,
    }: {
      assessmentId: string
      input: AssessmentActionInput
    }) => {
      const updated = await archiveAssessmentApi(assessmentId, input)
      queryClient.setQueryData(
        queryKeys.assessments.detail(updated.id),
        updated,
      )
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
      return updated
    },
  })
}

export function useReleaseResultsNowMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      assessmentId,
      input,
    }: {
      assessmentId: string
      input: AssessmentActionInput
    }) => {
      const updated = await releaseResultsNowApi(assessmentId, input)
      queryClient.setQueryData(
        queryKeys.assessments.detail(updated.id),
        updated,
      )
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
      return updated
    },
  })
}

export function useDeleteAssessmentMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (assessmentId: string) => {
      await deleteAssessmentApi(assessmentId)
      queryClient.removeQueries({
        queryKey: queryKeys.assessments.detail(assessmentId),
      })
      await queryClient.invalidateQueries({
        queryKey: queryKeys.assessments.root,
      })
    },
  })
}
