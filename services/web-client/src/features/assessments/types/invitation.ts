import type { AssessmentWindowState } from "@/features/assessments/types/assessment"

export type InvitationDeliveryStatus =
  | "PENDING"
  | "SENT"
  | "FAILED"
  | "NOT_SENT"

export type InvitationActiveFilter = "ALL" | "ACTIVE" | "REVOKED"

export interface AssessmentInvitationItem {
  id: string
  assessmentId: string
  email: string
  userId: string | null
  userFullName: string | null
  userEmailVerified: boolean | null
  deliveryStatus: InvitationDeliveryStatus
  lastDeliveryError: string | null
  invitedAt: string
  lastSentAt: string | null
  revokedAt: string | null
  revoked: boolean
  canRevoke: boolean
  attemptStatus: string | null
}

export interface AssessmentInvitationPage {
  items: AssessmentInvitationItem[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
  hasPrevious: boolean
  activeCount: number
  revokedCount: number
  pendingCount: number
  sentCount: number
  failedCount: number
  notSentCount: number
}

export interface ListInvitationsParams {
  page: number
  size: number
  status?: InvitationActiveFilter
  deliveryStatus?: InvitationDeliveryStatus
  search?: string
}

export interface BatchInviteInput {
  emails: string[]
}

export interface RejectedInviteItem {
  email: string
  reason: string
}

export interface BatchInviteResponse {
  invitedCount: number
  reactivatedCount: number
  alreadyInvitedCount: number
  rejectedCount: number
  invitations: AssessmentInvitationItem[]
  rejected: RejectedInviteItem[]
}

export interface ResendUnsentResponse {
  queuedCount: number
  alreadyPendingCount: number
}

export interface CandidatePreflightDetail {
  assessmentId: string
  title: string
  description: string | null
  instructionsMarkdown: string | null
  durationMinutes: number
  startsAt: string | null
  endsAt: string | null
  windowState: AssessmentWindowState
  questionCount: number
  totalMarks: number
  attemptId: string | null
  attemptStatus: string | null
  canStart: boolean
  canResume: boolean
}
