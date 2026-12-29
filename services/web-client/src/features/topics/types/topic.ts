export interface TopicNode {
  id: string
  name: string
  slug: string
  description: string | null
  parentId: string | null
  depth: number
  displayOrder: number
  lockVersion: number
  createdBy: string | null
  createdAt: string
  updatedAt: string
  children: TopicNode[]
}

export interface TopicTree {
  roots: TopicNode[]
  flat: TopicNode[]
}

export interface CreateTopicInput {
  name: string
  slug?: string
  description?: string
  parentId?: string | null
  displayOrder?: number
}

export interface UpdateTopicInput {
  name: string
  slug?: string
  description?: string
  parentId?: string | null
  displayOrder?: number
  lockVersion: number
}
