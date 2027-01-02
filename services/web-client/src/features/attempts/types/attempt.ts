import type {
  AssessmentWindowState,
  ResultReleasePolicy,
} from "@/features/assessments/types/assessment"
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

export interface AttemptSubmitResponse {
  attemptId: string
  status: AttemptStatus
  submittedAt: string | null
  finalizedAt: string | null
}

export interface AttemptStatusResponse {
  attemptId: string
  assessmentId: string
  title: string
  durationMinutes: number
  status: AttemptStatus
  startedAt: string
  deadlineAt: string
  serverTime: string
  submittedAt: string | null
  finalizedAt: string | null
  resultReleasePolicy?: ResultReleasePolicy
  resultReleaseAt: string | null
  resultsReleased: boolean
  answeredCount?: number
  questionCount?: number
}

export type AnswerGradingStatus = "PENDING" | "GRADED" | "UNGRADED"

export interface ReviewOptionItem {
  optionSnapshotId: string
  optionOrder: number
  labelMarkdown: string
  correct: boolean
}

export interface ReviewQuestionItem {
  questionSnapshotId: string
  questionOrder: number
  questionType: QuestionType
  marks: number
  negativeMarks: number
  promptMarkdown: string
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  explanationMarkdown: string | null
  options: ReviewOptionItem[]
  candidateAnswer: McqAnswerPayload | null
  gradingStatus: AnswerGradingStatus
  marksAwarded: number | null
}

export interface AttemptReviewResponse {
  attemptId: string
  assessmentId: string
  title: string
  status: AttemptStatus
  startedAt: string
  deadlineAt: string
  submittedAt: string | null
  finalizedAt: string | null
  resultReleaseAt: string | null
  score: number
  maxScore: number
  questions: ReviewQuestionItem[]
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
  resultReleaseAt?: string | null
  resultsReleased?: boolean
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
