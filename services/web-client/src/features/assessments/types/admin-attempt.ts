import type {
  AttemptStatus,
  ReviewQuestionItem,
} from "@/features/attempts/types/attempt"

export type AdminAttemptFilterStatus =
  | "NOT_STARTED"
  | "IN_PROGRESS"
  | "SUBMITTED"
  | "EXPIRED"
  | "STOPPED"
  | "TERMINATED"
  | "RESET"

export interface AdminAttemptSummary {
  attemptId: string | null
  assessmentId: string
  userId: string | null
  candidateEmail: string
  candidateName: string | null
  attemptNumber: number | null
  status: AdminAttemptFilterStatus
  startedAt: string | null
  deadlineAt: string | null
  submittedAt: string | null
  finalizedAt: string | null
  terminatedAt: string | null
  terminatedBy: string | null
  terminationReason: string | null
  resetAt: string | null
  resetBy: string | null
  score: number | null
  maxScore: number | null
}

export interface AdminAttemptPage {
  items: AdminAttemptSummary[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
  hasPrevious: boolean
  notStartedCount: number
  inProgressCount: number
  submittedCount: number
  expiredCount: number
  stoppedCount: number
  terminatedCount: number
  resetCount: number
}

export interface AdminAttemptDetail {
  attemptId: string
  assessmentId: string
  userId: string
  candidateEmail: string
  candidateName: string | null
  attemptNumber: number
  status: AttemptStatus
  startedAt: string
  deadlineAt: string
  submittedAt: string | null
  finalizedAt: string | null
  terminatedAt: string | null
  terminatedBy: string | null
  terminationReason: string | null
  resetAt: string | null
  resetBy: string | null
  score: number | null
  maxScore: number | null
  questions: ReviewQuestionItem[]
}

export interface StopAssessmentResult {
  assessmentId: string
  stoppedAt: string
  stoppedAttemptCount: number
  lockVersion: number
}

export interface AdminAttemptActionResult {
  attemptId: string
  assessmentId: string
  userId: string
  status: AttemptStatus
  finalizedAt: string | null
  terminatedAt: string | null
  terminatedBy: string | null
  terminationReason: string | null
  resetAt: string | null
  resetBy: string | null
  score: number | null
  maxScore: number | null
}

export interface ListAdminAttemptsParams {
  page: number
  size: number
  status?: AdminAttemptFilterStatus | "ALL"
  search?: string
}
