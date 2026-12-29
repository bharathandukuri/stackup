import type { TopicNode } from "@/features/topics/types/topic"

export interface FlatTopicOption {
  id: string
  label: string
}

/**
 * Flattens a 2-level topic tree into indented `"Subject"` and `"Subject / Subtopic"` items.
 */
export function flattenTopicOptions(roots: TopicNode[]): FlatTopicOption[] {
  const result: FlatTopicOption[] = []
  for (const root of roots) {
    result.push({ id: root.id, label: root.name })
    for (const child of root.children) {
      result.push({ id: child.id, label: `${root.name} / ${child.name}` })
    }
  }
  return result
}

/**
 * Resolves a topic ID to the matching node and its optional parent subject.
 */
export function findTopicSelection(roots: TopicNode[], topicId: string | null) {
  if (!topicId) {
    return null
  }
  for (const root of roots) {
    if (root.id === topicId) {
      return { topic: root, parent: null as TopicNode | null }
    }
    const child = root.children.find((item) => item.id === topicId)
    if (child) {
      return { topic: child, parent: root }
    }
  }
  return null
}
