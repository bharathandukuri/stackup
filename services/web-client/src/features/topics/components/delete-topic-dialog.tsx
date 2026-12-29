import { useState } from "react"
import { AlertCircleIcon, Trash2Icon } from "lucide-react"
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
import { useDeleteTopicMutation } from "@/features/topics/hooks/use-topics-queries"
import type { TopicNode } from "@/features/topics/types/topic"
import { parseApiError } from "@/lib/api-error"
import { notify } from "@/lib/notify"

export interface DeleteTopicDialogProps {
  topic: TopicNode | null
  onOpenChange: (open: boolean) => void
  onDeleted?: (deletedId: string) => void
}

export function DeleteTopicDialog({
  topic,
  onOpenChange,
  onDeleted,
}: DeleteTopicDialogProps) {
  const deleteMutation = useDeleteTopicMutation()
  const [errorState, setErrorState] = useState<{
    topicId: string
    message: string
  } | null>(null)

  const errorMessage =
    topic && errorState?.topicId === topic.id ? errorState.message : null

  const handleConfirm = async (event: React.MouseEvent) => {
    event.preventDefault()
    if (!topic) {
      return
    }
    setErrorState(null)
    try {
      await deleteMutation.mutateAsync(topic.id)
      notify.success("Topic deleted", {
        description: `${topic.name} has been removed.`,
      })
      onDeleted?.(topic.id)
      onOpenChange(false)
    } catch (error) {
      const parsed = parseApiError(error)
      setErrorState({ topicId: topic.id, message: parsed.message })
    }
  }

  return (
    <AlertDialog
      open={topic !== null}
      onOpenChange={(nextOpen) => {
        if (!nextOpen) {
          setErrorState(null)
        }
        onOpenChange(nextOpen)
      }}
    >
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogMedia className="bg-destructive/10 text-destructive">
            <Trash2Icon />
          </AlertDialogMedia>
          <AlertDialogTitle>Delete topic?</AlertDialogTitle>
          <AlertDialogDescription>
            {topic
              ? `Permanently delete "${topic.name}". Subjects with subtopics or topics assigned to MCQs cannot be deleted.`
              : ""}
          </AlertDialogDescription>
        </AlertDialogHeader>

        {errorMessage && (
          <Alert variant="destructive" className="rounded-xl">
            <AlertCircleIcon />
            <AlertDescription>{errorMessage}</AlertDescription>
          </Alert>
        )}

        <AlertDialogFooter>
          <AlertDialogCancel disabled={deleteMutation.isPending}>
            Cancel
          </AlertDialogCancel>
          <AlertDialogAction
            variant="destructive"
            disabled={deleteMutation.isPending}
            onClick={handleConfirm}
          >
            {deleteMutation.isPending ? (
              <>
                <Spinner />
                Deleting...
              </>
            ) : (
              "Delete topic"
            )}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
