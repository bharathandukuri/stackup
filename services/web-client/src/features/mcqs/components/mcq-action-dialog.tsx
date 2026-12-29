import { useMemo, useState } from "react"
import {
  AlertCircleIcon,
  FolderInputIcon,
  ShieldAlertIcon,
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
import { Field, FieldLabel } from "@/components/ui/field"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Spinner } from "@/components/ui/spinner"
import type { McqStatus, McqSummary } from "@/features/mcqs/types/mcq"
import type { TopicNode } from "@/features/topics/types/topic"
import { flattenTopicOptions } from "@/features/topics/utils/topic-tree"

export type PendingMcqAction =
  | {
      type: "delete"
      mcq: McqSummary
    }
  | {
      type: "bulk-delete"
      mcqs: McqSummary[]
    }
  | {
      type: "bulk-status"
      mcqs: McqSummary[]
      nextStatus: McqStatus
    }
  | {
      type: "bulk-topic"
      mcqs: McqSummary[]
      roots: TopicNode[]
    }

export interface McqActionDialogProps {
  action: PendingMcqAction | null
  isPending: boolean
  errorMessage?: string | null
  onOpenChange: (open: boolean) => void
  onConfirm: (options?: { targetTopicId?: string }) => Promise<void>
}

export function McqActionDialog({
  action,
  isPending,
  errorMessage,
  onOpenChange,
  onConfirm,
}: McqActionDialogProps) {
  const [selectedTopicId, setSelectedTopicId] = useState("")

  const topicOptions = useMemo(() => {
    if (action?.type !== "bulk-topic") {
      return []
    }
    return flattenTopicOptions(action.roots)
  }, [action])

  const selectedTopic = topicOptions.find(
    (item) => item.id === selectedTopicId,
  )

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
          title: "Delete MCQ?",
          description:
            "This permanently removes the question and unlinks any unused media references.",
          confirmLabel: "Delete MCQ",
          pendingLabel: "Deleting...",
          isDestructive: true,
        }
      case "bulk-delete": {
        const count = action.mcqs.length
        return {
          title: `Delete ${count} selected question${count === 1 ? "" : "s"}?`,
          description: `This permanently deletes ${count} question${count === 1 ? "" : "s"}. If any question is used in a published assessment, nothing will be changed.`,
          confirmLabel: `Delete ${count} MCQ${count === 1 ? "" : "s"}`,
          pendingLabel: "Deleting...",
          isDestructive: true,
        }
      }
      case "bulk-status": {
        const count = action.mcqs.length
        return {
          title: `Set ${count} question${count === 1 ? "" : "s"} to ${action.nextStatus}?`,
          description: `Updates the lifecycle status of ${count} selected MCQ${count === 1 ? "" : "s"} to ${action.nextStatus}.`,
          confirmLabel: `Set ${action.nextStatus}`,
          pendingLabel: "Updating...",
          isDestructive: false,
        }
      }
      case "bulk-topic": {
        const count = action.mcqs.length
        return {
          title: `Move ${count} question${count === 1 ? "" : "s"} to another topic?`,
          description: `Reassigns ${count} selected MCQ${count === 1 ? "" : "s"} to the chosen subject or subtopic.`,
          confirmLabel: `Move ${count} MCQ${count === 1 ? "" : "s"}`,
          pendingLabel: "Moving...",
          isDestructive: false,
        }
      }
    }
  }, [action])

  const requiresTopic = action?.type === "bulk-topic"
  const canConfirm = !isPending && (!requiresTopic || Boolean(selectedTopicId))

  return (
    <AlertDialog
      open={action !== null}
      onOpenChange={(nextOpen) => {
        if (!nextOpen) {
          setSelectedTopicId("")
        }
        onOpenChange(nextOpen)
      }}
    >
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogMedia
            className={
              copy.isDestructive
                ? "bg-destructive/10 text-destructive"
                : "bg-primary/10 text-primary"
            }
          >
            {copy.isDestructive ? (
              <Trash2Icon />
            ) : action?.type === "bulk-topic" ? (
              <FolderInputIcon />
            ) : (
              <ShieldAlertIcon />
            )}
          </AlertDialogMedia>
          <AlertDialogTitle>{copy.title}</AlertDialogTitle>
          <AlertDialogDescription>{copy.description}</AlertDialogDescription>
        </AlertDialogHeader>

        {requiresTopic && (
          <Field>
            <FieldLabel htmlFor="bulk-move-topic-select">
              Destination topic
            </FieldLabel>
            <Select
              value={selectedTopicId}
              disabled={isPending}
              onValueChange={(nextValue) =>
                setSelectedTopicId(nextValue ?? "")
              }
            >
              <SelectTrigger id="bulk-move-topic-select" className="w-full">
                <SelectValue>
                  {selectedTopic
                    ? selectedTopic.label
                    : "Select destination topic..."}
                </SelectValue>
              </SelectTrigger>
              <SelectContent>
                {topicOptions.map((item) => (
                  <SelectItem key={item.id} value={item.id}>
                    {item.label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </Field>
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
            disabled={!canConfirm}
            onClick={(event) => {
              event.preventDefault()
              void onConfirm(
                requiresTopic ? { targetTopicId: selectedTopicId } : undefined,
              )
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
