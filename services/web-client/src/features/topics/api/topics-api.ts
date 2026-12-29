import type {
  CreateTopicInput,
  TopicNode,
  TopicTree,
  UpdateTopicInput,
} from "@/features/topics/types/topic"
import apiClient from "@/lib/api-client"

export async function listTopicsApi(search?: string): Promise<TopicTree> {
  const trimmed = search?.trim()
  const params = trimmed ? { search: trimmed } : undefined
  const { data } = await apiClient.get<TopicTree>("/topics", { params })
  return data
}

export async function getTopicApi(topicId: string): Promise<TopicNode> {
  const { data } = await apiClient.get<TopicNode>(`/topics/${topicId}`)
  return data
}

export async function createTopicApi(
  input: CreateTopicInput,
): Promise<TopicNode> {
  const { data } = await apiClient.post<TopicNode>("/topics", {
    name: input.name,
    slug: input.slug || undefined,
    description: input.description || undefined,
    parentId: input.parentId ?? null,
    displayOrder: input.displayOrder ?? 0,
  })
  return data
}

export async function updateTopicApi(
  topicId: string,
  input: UpdateTopicInput,
): Promise<TopicNode> {
  const { data } = await apiClient.put<TopicNode>(`/topics/${topicId}`, {
    name: input.name,
    slug: input.slug || undefined,
    description: input.description || undefined,
    parentId: input.parentId ?? null,
    displayOrder: input.displayOrder ?? 0,
    lockVersion: input.lockVersion,
  })
  return data
}

export async function deleteTopicApi(topicId: string): Promise<void> {
  await apiClient.delete(`/topics/${topicId}`)
}
