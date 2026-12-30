import { useMemo } from "react"
import {
  AlertCircleIcon,
  ArchiveIcon,
  RotateCcwIcon,
  Trash2Icon,
} from "lucide-react"
import { Alert, AlertDescription } from "@/components/ui/alert"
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
          description: `Retires "${action.assessment.title}" permanently while keeping its frozen snapshot and history intact. Archived assessments cannot be edited or unarchived.`,
          confirmLabel: "Archive assessment",
          pendingLabel: "Archiving...",
          isDestructive: true,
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
            ) : (
              <Trash2Icon />
            )}
          </AlertDialogMedia>
          <AlertDialogTitle>{copy.title}</AlertDialogTitle>
          <AlertDialogDescription>{copy.description}</AlertDialogDescription>
        </AlertDialogHeader>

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
