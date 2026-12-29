export type McqDifficulty = "EASY" | "MEDIUM" | "HARD"
export type McqSelectionMode = "SINGLE" | "MULTI"
export type McqStatus = "DRAFT" | "PUBLISHED" | "ARCHIVED"

export interface McqOptionInput {
  labelMarkdown: string
  correct: boolean
}

export interface McqOption {
  id: string
  optionOrder: number
  labelMarkdown: string
  correct: boolean
}

export interface McqSummary {
  id: string
  topicId: string
  topicName: string
  promptMarkdown: string
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  status: McqStatus
  optionCount: number
  lockVersion: number
  usedInPublishedAssessment: boolean
  createdAt: string
  updatedAt: string
}

export interface McqDetail {
  id: string
  topicId: string
  topicName: string
  parentTopicId: string | null
  promptMarkdown: string
  explanationMarkdown: string | null
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  status: McqStatus
  options: McqOption[]
  lockVersion: number
  usedInPublishedAssessment: boolean
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface McqPage {
  items: McqSummary[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
  hasPrevious: boolean
}

export interface BulkMcqActionResponse {
  affectedCount: number
}

export interface ListMcqsParams {
  page: number
  size: number
  search?: string
  topicId?: string
  difficulty?: McqDifficulty
  status?: McqStatus
  sortBy?: "createdAt" | "updatedAt" | "difficulty" | "status"
  sortDir?: "asc" | "desc"
}

export interface StagedMcqImagePart {
  uploadKey: string
  file: File
}

export interface CreateMcqInput {
  topicId: string
  promptMarkdown: string
  explanationMarkdown?: string | null
  options: McqOptionInput[]
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  status: McqStatus
  stagedImages?: StagedMcqImagePart[]
}

export interface UpdateMcqInput {
  topicId: string
  promptMarkdown: string
  explanationMarkdown?: string | null
  options: McqOptionInput[]
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  status: McqStatus
  lockVersion: number
  stagedImages?: StagedMcqImagePart[]
}

export interface UpdateMcqStatusInput {
  status: McqStatus
  lockVersion: number
}
