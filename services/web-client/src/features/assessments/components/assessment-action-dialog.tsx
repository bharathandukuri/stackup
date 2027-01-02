import { useMemo } from "react"
import {
  AlertCircleIcon,
  AlertTriangleIcon,
  ArchiveIcon,
  EyeIcon,
  RotateCcwIcon,
  Trash2Icon,
} from "lucide-react"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogMedia,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Spinner } from "@/components/ui/spinner"
import type { AssessmentSummary } from "@/features/assessments/types/assessment"

export type PendingAssessmentAction =
  | {
      type: "delete"
      assessment: AssessmentSummary
    }
  | {
      type: "unpublish"
      assessment: AssessmentSummary
    }
  | {
      type: "archive"
      assessment: AssessmentSummary
    }
  | {
      type: "release-results"
      assessment: AssessmentSummary
    }

export interface AssessmentActionDialogProps {
  action: PendingAssessmentAction | null
  isPending: boolean
  errorMessage?: string | null
  onOpenChange: (open: boolean) => void
  onConfirm: () => Promise<void>
}

export function AssessmentActionDialog({
  action,
  isPending,
  errorMessage,
  onOpenChange,
  onConfirm,
}: AssessmentActionDialogProps) {
  const copy = useMemo(() => {
    if (!action) {
      return {
        title: "",
        description: "",
        confirmLabel: "Confirm",
        pendingLabel: "Applying...",
        isDestructive: false,
      }
    }

    switch (action.type) {
      case "delete":
        return {
          title: "Delete draft assessment?",
          description: `This permanently deletes "${action.assessment.title}" and its draft question list. Source MCQs remain untouched.`,
          confirmLabel: "Delete assessment",
          pendingLabel: "Deleting...",
          isDestructive: true,
        }
      case "unpublish":
        return {
          title: "Unpublish assessment?",
          description: `Moves "${action.assessment.title}" back to draft so it can be edited again. Fails if candidates have already started attempts.`,
          confirmLabel: "Unpublish",
          pendingLabel: "Unpublishing...",
          isDestructive: false,
        }
      case "archive":
        return {
          title: "Archive assessment?",
          description: `Archiving is permanent. "${action.assessment.title}" will be retired with its frozen snapshot and history kept, and it cannot be edited or unarchived.`,
          confirmLabel: "Archive permanently",
          pendingLabel: "Archiving...",
          isDestructive: true,
        }
      case "release-results":
        return {
          title: "Release results now?",
          description: `Immediately unlocks scores, correct answers, and explanations for "${action.assessment.title}".`,
          confirmLabel: "Release results",
          pendingLabel: "Releasing...",
          isDestructive: false,
        }
    }
  }, [action])

  return (
    <AlertDialog open={action !== null} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogMedia
            className={
              copy.isDestructive
                ? "bg-destructive/10 text-destructive"
                : "bg-primary/10 text-primary"
            }
          >
            {action?.type === "archive" ? (
              <ArchiveIcon />
            ) : action?.type === "unpublish" ? (
              <RotateCcwIcon />
            ) : action?.type === "release-results" ? (
              <EyeIcon />
            ) : (
              <Trash2Icon />
            )}
          </AlertDialogMedia>
          <AlertDialogTitle>{copy.title}</AlertDialogTitle>
          <AlertDialogDescription>{copy.description}</AlertDialogDescription>
        </AlertDialogHeader>

        {action?.type === "unpublish" &&
          (action.assessment.activeInvitationCount ?? 0) > 0 && (
            <Alert className="rounded-xl border-amber-500/45 bg-amber-500/8">
              <AlertTriangleIcon className="text-amber-600 dark:text-amber-400" />
              <AlertTitle>Invitations will require resend</AlertTitle>
              <AlertDescription>
                This assessment has {action.assessment.activeInvitationCount}{" "}
                active{" "}
                {action.assessment.activeInvitationCount === 1
                  ? "invitation"
                  : "invitations"}
                . Unpublishing hides the assessment from candidates and cancels
                queued emails—remember to resend invitations after republishing.
              </AlertDescription>
            </Alert>
          )}

        {errorMessage && (
          <Alert variant="destructive" className="rounded-xl">
            <AlertCircleIcon />
            <AlertDescription>{errorMessage}</AlertDescription>
          </Alert>
        )}

        <AlertDialogFooter>
          <AlertDialogCancel disabled={isPending}>Cancel</AlertDialogCancel>
          <AlertDialogAction
            variant={copy.isDestructive ? "destructive" : "default"}
            disabled={isPending}
            onClick={(event) => {
              event.preventDefault()
              void onConfirm()
            }}
          >
            {isPending ? (
              <>
                <Spinner />
                {copy.pendingLabel}
              </>
            ) : (
              copy.confirmLabel
            )}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
