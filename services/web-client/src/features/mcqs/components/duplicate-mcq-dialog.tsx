import { useMemo, useState } from "react"
import { AlertCircleIcon, CopyIcon } from "lucide-react"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { Field, FieldLabel } from "@/components/ui/field"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Spinner } from "@/components/ui/spinner"
import { useDuplicateMcqMutation } from "@/features/mcqs/hooks/use-mcqs-queries"
import type { McqDetail, McqSummary } from "@/features/mcqs/types/mcq"
import type { TopicNode } from "@/features/topics/types/topic"
import { flattenTopicOptions } from "@/features/topics/utils/topic-tree"
import { parseApiError } from "@/lib/api-error"
import { notify } from "@/lib/notify"

const KEEP_ORIGINAL_VALUE = "__keep_original__"

export interface DuplicateMcqDialogProps {
  mcq: McqSummary | null
  roots: TopicNode[]
  onOpenChange: (open: boolean) => void
  onDuplicated?: (created: McqDetail) => void
}

export function DuplicateMcqDialog({
  mcq,
  roots,
  onOpenChange,
  onDuplicated,
}: DuplicateMcqDialogProps) {
  const duplicateMutation = useDuplicateMcqMutation()
  const [selectionState, setSelectionState] = useState<{
    mcqId: string
    topicId: string
  } | null>(null)
  const [errorState, setErrorState] = useState<{
    mcqId: string
    message: string
  } | null>(null)

  const topicOptions = useMemo(() => flattenTopicOptions(roots), [roots])

  const selectedValue =
    mcq && selectionState?.mcqId === mcq.id
      ? selectionState.topicId
      : KEEP_ORIGINAL_VALUE

  const errorMessage =
    mcq && errorState?.mcqId === mcq.id ? errorState.message : null

  const selectedTopic = topicOptions.find((item) => item.id === selectedValue)

  const handleConfirm = async () => {
    if (!mcq) {
      return
    }
    setErrorState(null)
    try {
      const targetTopicId =
        selectedValue === KEEP_ORIGINAL_VALUE ? null : selectedValue
      const duplicated = await duplicateMutation.mutateAsync({
        mcqId: mcq.id,
        topicId: targetTopicId,
      })
      notify.success("MCQ duplicated", {
        description: `Created a draft copy in ${duplicated.topicName}.`,
      })
      onDuplicated?.(duplicated)
      onOpenChange(false)
    } catch (error) {
      const parsed = parseApiError(error)
      setErrorState({ mcqId: mcq.id, message: parsed.message })
    }
  }

  return (
    <Dialog
      open={mcq !== null}
      onOpenChange={(nextOpen) => {
        if (!nextOpen && !duplicateMutation.isPending) {
          setErrorState(null)
          onOpenChange(false)
        }
      }}
    >
      <DialogContent className="rounded-3xl sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <CopyIcon className="size-4 text-primary" />
            Duplicate MCQ
          </DialogTitle>
          <DialogDescription>
            Creates a new Draft copy with all prompt text, options, and media
            references. Choose a destination topic or keep the current topic.
          </DialogDescription>
        </DialogHeader>

        {errorMessage && (
          <Alert variant="destructive" className="rounded-xl">
            <AlertCircleIcon />
            <AlertDescription>{errorMessage}</AlertDescription>
          </Alert>
        )}

        <Field>
          <FieldLabel htmlFor="duplicate-mcq-topic">Target topic</FieldLabel>
          <Select
            value={selectedValue}
            disabled={duplicateMutation.isPending}
            onValueChange={(nextValue) => {
              if (mcq && nextValue) {
                setSelectionState({ mcqId: mcq.id, topicId: nextValue })
              }
            }}
          >
            <SelectTrigger id="duplicate-mcq-topic" className="w-full">
              <SelectValue>
                {selectedValue === KEEP_ORIGINAL_VALUE
                  ? `Same topic (${mcq?.topicName ?? "current"})`
                  : (selectedTopic?.label ?? "Select topic")}
              </SelectValue>
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={KEEP_ORIGINAL_VALUE}>
                Same topic ({mcq?.topicName ?? "current"})
              </SelectItem>
              {topicOptions.map((item) => (
                <SelectItem key={item.id} value={item.id}>
                  {item.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </Field>

        <DialogFooter className="pt-2">
          <Button
            type="button"
            variant="outline"
            disabled={duplicateMutation.isPending}
            onClick={() => onOpenChange(false)}
          >
            Cancel
          </Button>
          <Button
            type="button"
            disabled={duplicateMutation.isPending}
            onClick={() => void handleConfirm()}
          >
            {duplicateMutation.isPending ? (
              <>
                <Spinner />
                Duplicating...
              </>
            ) : (
              "Create copy"
            )}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
