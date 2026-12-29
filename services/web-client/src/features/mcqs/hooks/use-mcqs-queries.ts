import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import {
  bulkDeleteMcqsApi,
  bulkUpdateMcqStatusApi,
  bulkUpdateMcqTopicApi,
  createMcqApi,
  deleteMcqApi,
  duplicateMcqApi,
  getMcqApi,
  listMcqsApi,
  updateMcqApi,
  updateMcqStatusApi,
} from "@/features/mcqs/api/mcqs-api"
import type {
  CreateMcqInput,
  ListMcqsParams,
  McqStatus,
  UpdateMcqInput,
  UpdateMcqStatusInput,
} from "@/features/mcqs/types/mcq"
import { queryKeys } from "@/lib/query-keys"

export function useMcqsQuery(params: ListMcqsParams, enabled = true) {
  const normalizedKey = {
    page: params.page,
    size: params.size,
    search: params.search?.trim() || "",
    topicId: params.topicId ?? "",
    difficulty: params.difficulty ?? "",
    status: params.status ?? "",
    sortBy: params.sortBy ?? "createdAt",
    sortDir: params.sortDir ?? "desc",
  }

  return useQuery({
    queryKey: queryKeys.mcqs.list(normalizedKey),
    queryFn: () => listMcqsApi(params),
    placeholderData: keepPreviousData,
    enabled,
  })
}

export function useMcqQuery(mcqId: string | null, enabled = true) {
  return useQuery({
    queryKey: queryKeys.mcqs.detail(mcqId ?? ""),
    queryFn: () => getMcqApi(mcqId!),
    enabled: enabled && Boolean(mcqId),
  })
}

export function useCreateMcqMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: CreateMcqInput) => {
      const created = await createMcqApi(input)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
      return created
    },
  })
}

export function useUpdateMcqMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      mcqId,
      input,
    }: {
      mcqId: string
      input: UpdateMcqInput
    }) => {
      const updated = await updateMcqApi(mcqId, input)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
      return updated
    },
  })
}

export function useUpdateMcqStatusMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      mcqId,
      input,
    }: {
      mcqId: string
      input: UpdateMcqStatusInput
    }) => {
      const updated = await updateMcqStatusApi(mcqId, input)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
      return updated
    },
  })
}

export function useDuplicateMcqMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      mcqId,
      topicId,
    }: {
      mcqId: string
      topicId?: string | null
    }) => {
      const duplicated = await duplicateMcqApi(mcqId, topicId)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
      return duplicated
    },
  })
}

export function useDeleteMcqMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (mcqId: string) => {
      await deleteMcqApi(mcqId)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
    },
  })
}

export function useBulkDeleteMcqsMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (ids: string[]) => {
      const result = await bulkDeleteMcqsApi(ids)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
      return result
    },
  })
}

export function useBulkUpdateMcqStatusMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({ ids, status }: { ids: string[]; status: McqStatus }) => {
      const result = await bulkUpdateMcqStatusApi(ids, status)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
      return result
    },
  })
}

export function useBulkUpdateMcqTopicMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({ ids, topicId }: { ids: string[]; topicId: string }) => {
      const result = await bulkUpdateMcqTopicApi(ids, topicId)
      await queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root })
      return result
    },
  })
}
