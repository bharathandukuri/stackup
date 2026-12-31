import type { AssessmentWindowState } from "@/features/assessments/types/assessment"
import type { McqDifficulty, McqSelectionMode } from "@/features/mcqs/types/mcq"

export type AttemptStatus =
  | "IN_PROGRESS"
  | "SUBMITTED"
  | "EXPIRED"
  | "STOPPED"
  | "TERMINATED"
  | "RESET"

export type QuestionType = "MCQ"

export interface McqAnswerPayload {
  selectedOptionIds: string[]
}

export interface SanitizedOption {
  optionSnapshotId: string
  optionOrder: number
  labelMarkdown: string
}

export interface SanitizedQuestion {
  questionSnapshotId: string
  questionOrder: number
  questionType: QuestionType
  marks: number
  negativeMarks: number
  promptMarkdown: string
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  options: SanitizedOption[]
}

export interface SanitizedAssessmentPaper {
  assessmentId: string
  publishedAt: string
  questions: SanitizedQuestion[]
}

export interface SavedAnswerItem {
  questionSnapshotId: string
  questionType: QuestionType
  answerPayload: McqAnswerPayload
  clientSeq: number
}

export interface AttemptSessionResponse {
  attemptId: string
  assessmentId: string
  title: string
  description: string | null
  instructionsMarkdown: string | null
  durationMinutes: number
  startsAt: string | null
  endsAt: string | null
  startedAt: string
  deadlineAt: string
  serverTime: string
  sessionId: string
  sessionEpoch: number
  status: AttemptStatus
  paper: SanitizedAssessmentPaper
  answers: SavedAnswerItem[]
}

export interface SaveAnswerRequest {
  sessionId: string
  clientSeq: number
  questionType: QuestionType
  answerPayload: McqAnswerPayload
}

export interface SaveAnswerResult {
  attemptId: string
  questionSnapshotId: string
  sessionEpoch: number
  clientSeq: number
  savedAt: string
}

export interface CandidateAssessmentSummary {
  assessmentId: string
  title: string
  description: string | null
  durationMinutes: number
  startsAt: string | null
  endsAt: string | null
  windowState: AssessmentWindowState
  invitedAt: string
  attemptId: string | null
  attemptStatus: AttemptStatus | null
  canStart: boolean
  canResume: boolean
}

export interface CandidateAssessmentPage {
  items: CandidateAssessmentSummary[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
  hasPrevious: boolean
}
