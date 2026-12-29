import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import {
  createTopicApi,
  deleteTopicApi,
  getTopicApi,
  listTopicsApi,
  updateTopicApi,
} from "@/features/topics/api/topics-api"
import type {
  CreateTopicInput,
  UpdateTopicInput,
} from "@/features/topics/types/topic"
import { queryKeys } from "@/lib/query-keys"

export function useTopicsQuery(search?: string, enabled = true) {
  const normalizedSearch = search?.trim() ?? ""
  return useQuery({
    queryKey: queryKeys.topics.tree(normalizedSearch),
    queryFn: () => listTopicsApi(normalizedSearch),
    enabled,
  })
}

export function useTopicQuery(topicId: string | null, enabled = true) {
  return useQuery({
    queryKey: queryKeys.topics.detail(topicId ?? ""),
    queryFn: () => getTopicApi(topicId!),
    enabled: enabled && Boolean(topicId),
  })
}

export function useCreateTopicMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: CreateTopicInput) => {
      const created = await createTopicApi(input)
      await queryClient.invalidateQueries({ queryKey: queryKeys.topics.root })
      return created
    },
  })
}

export function useUpdateTopicMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      topicId,
      input,
    }: {
      topicId: string
      input: UpdateTopicInput
    }) => {
      const updated = await updateTopicApi(topicId, input)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.topics.root }),
        queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root }),
      ])
      return updated
    },
  })
}

export function useDeleteTopicMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (topicId: string) => {
      await deleteTopicApi(topicId)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.topics.root }),
        queryClient.invalidateQueries({ queryKey: queryKeys.mcqs.root }),
      ])
    },
  })
}
