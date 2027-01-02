import type {
  McqDifficulty,
  McqSelectionMode,
  McqStatus,
} from "@/features/mcqs/types/mcq"

export type AssessmentStatus = "DRAFT" | "PUBLISHED" | "ARCHIVED"
export type AssessmentWindowState =
  | "UNSCHEDULED"
  | "UPCOMING"
  | "LIVE"
  | "ENDED"

export type ResultReleasePolicy =
  | "AFTER_WINDOW_ENDS"
  | "IMMEDIATELY_ON_SUBMIT"
  | "SCHEDULED_AT"

export type AssessmentSortField =
  | "createdAt"
  | "updatedAt"
  | "startsAt"
  | "title"
  | "durationMinutes"

export interface AssessmentSummary {
  id: string
  title: string
  status: AssessmentStatus
  windowState: AssessmentWindowState
  durationMinutes: number
  startsAt: string | null
  endsAt: string | null
  publishedAt: string | null
  archivedAt: string | null
  resultReleasePolicy?: ResultReleasePolicy
  resultsReleaseAt?: string | null
  resultsReleasedAt?: string | null
  questionCount: number
  totalMarks: number
  lockVersion: number
  activeInvitationCount?: number
  createdAt: string
  updatedAt: string
}

export interface AssessmentPage {
  items: AssessmentSummary[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
  hasPrevious: boolean
}

export interface AssessmentOption {
  id: string
  optionOrder: number
  labelMarkdown: string
  correct: boolean
}

export interface AssessmentQuestion {
  id: string
  sourceMcqId: string
  questionOrder: number
  marks: number
  negativeMarks: number
  promptMarkdown: string
  explanationMarkdown: string | null
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  sourceMcqStatus: McqStatus
  unpublishedWarning: boolean
  options: AssessmentOption[]
}

export interface AssessmentDetail {
  id: string
  title: string
  description: string | null
  instructionsMarkdown: string | null
  status: AssessmentStatus
  windowState: AssessmentWindowState
  durationMinutes: number
  startsAt: string | null
  endsAt: string | null
  publishedAt: string | null
  archivedAt: string | null
  stoppedAt?: string | null
  resultReleasePolicy?: ResultReleasePolicy
  resultsReleaseAt?: string | null
  resultsReleasedAt?: string | null
  lockVersion: number
  hasUnpublishedQuestions: boolean
  activeInvitationCount?: number
  totalMarks: number
  questions: AssessmentQuestion[]
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface ListAssessmentsParams {
  page: number
  size: number
  search?: string
  status?: AssessmentStatus
  windowState?: AssessmentWindowState
  sortBy?: AssessmentSortField
  sortDir?: "asc" | "desc"
}

export interface CreateAssessmentInput {
  title: string
  description?: string | null
  instructionsMarkdown?: string | null
  durationMinutes: number
  startsAt?: string | null
  endsAt?: string | null
  resultReleasePolicy?: ResultReleasePolicy
  resultsReleaseAt?: string | null
}

export interface UpdateAssessmentInput extends CreateAssessmentInput {
  lockVersion: number
}

export interface AssessmentQuestionItemInput {
  mcqId: string
  marks: number
  negativeMarks: number
}

export interface ReplaceAssessmentQuestionsInput {
  lockVersion: number
  questions: AssessmentQuestionItemInput[]
}

export interface AssessmentActionInput {
  lockVersion: number
}
