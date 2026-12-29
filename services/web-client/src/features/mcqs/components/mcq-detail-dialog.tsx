import { useMemo } from "react"
import {
  AlertCircleIcon,
  CheckCircle2Icon,
  CopyIcon,
  LockIcon,
  PencilIcon,
  RefreshCwIcon,
  Trash2Icon,
} from "lucide-react"
import { cn } from "cn"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import { Skeleton } from "@/components/ui/skeleton"
import { useMcqQuery } from "@/features/mcqs/hooks/use-mcqs-queries"
import type { McqDetail, McqSummary } from "@/features/mcqs/types/mcq"
import type { TopicNode } from "@/features/topics/types/topic"
import { findTopicSelection } from "@/features/topics/utils/topic-tree"
import { parseApiError } from "@/lib/api-error"

const OPTION_LETTERS = ["A", "B", "C", "D", "E", "F"] as const

export interface McqDetailDialogProps {
  mcqId: string | null
  roots: TopicNode[]
  onOpenChange: (open: boolean) => void
  onEdit: (mcq: McqDetail) => void
  onDuplicate: (mcq: McqSummary) => void
  onRequestDelete: (mcq: McqSummary) => void
}

function toSummary(detail: McqDetail): McqSummary {
  return {
    id: detail.id,
    topicId: detail.topicId,
    topicName: detail.topicName,
    promptMarkdown: detail.promptMarkdown,
    difficulty: detail.difficulty,
    selectionMode: detail.selectionMode,
    status: detail.status,
    optionCount: detail.options.length,
    lockVersion: detail.lockVersion,
    usedInPublishedAssessment: detail.usedInPublishedAssessment,
    createdAt: detail.createdAt,
    updatedAt: detail.updatedAt,
  }
}

export function McqDetailDialog({
  mcqId,
  roots,
  onOpenChange,
  onEdit,
  onDuplicate,
  onRequestDelete,
}: McqDetailDialogProps) {
  const open = mcqId !== null
  const mcqQuery = useMcqQuery(mcqId, open)
  const mcq = mcqQuery.data ?? null

  const topicBreadcrumb = useMemo(() => {
    if (!mcq) {
      return ""
    }
    const selection = findTopicSelection(roots, mcq.topicId)
    if (!selection) {
      return mcq.topicName
    }
    return selection.parent
      ? `${selection.parent.name} / ${selection.topic.name}`
      : selection.topic.name
  }, [mcq, roots])

  const sortedOptions = useMemo(() => {
    if (!mcq) {
      return []
    }
    return [...mcq.options].sort((a, b) => a.optionOrder - b.optionOrder)
  }, [mcq])

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="flex max-h-[90vh] flex-col gap-0 overflow-hidden rounded-3xl p-0 sm:max-w-3xl">
        <DialogHeader className="shrink-0 border-b border-border/70 px-6 py-4 pr-14">
          <DialogTitle className="flex flex-wrap items-center gap-2">
            <span>Question Preview</span>
            {mcq && (
              <>
                <Badge variant="outline" className="text-xs">
                  {mcq.difficulty}
                </Badge>
                <Badge variant="secondary" className="text-xs">
                  {mcq.selectionMode === "MULTI" ? "Multi-select" : "Single choice"}
                </Badge>
                <Badge
                  variant={
                    mcq.status === "PUBLISHED"
                      ? "default"
                      : mcq.status === "ARCHIVED"
                        ? "outline"
                        : "secondary"
                  }
                  className="text-xs"
                >
                  {mcq.status}
                </Badge>
              </>
            )}
          </DialogTitle>
          <DialogDescription>
            {mcq
              ? `Topic: ${topicBreadcrumb}`
              : "Inspect rendered prompt, answer choices, and explanation."}
          </DialogDescription>
        </DialogHeader>

        <div className="min-h-0 flex-1 space-y-6 overflow-y-auto px-6 py-5">
          {mcqQuery.isPending ? (
            <div className="space-y-4">
              <Skeleton className="h-24 w-full rounded-xl" />
              <Skeleton className="h-14 w-full rounded-xl" />
              <Skeleton className="h-14 w-full rounded-xl" />
              <Skeleton className="h-14 w-full rounded-xl" />
            </div>
          ) : mcqQuery.isError || !mcq ? (
            <Alert variant="destructive" className="rounded-2xl">
              <AlertCircleIcon />
              <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
                <span>
                  {mcqQuery.isError
                    ? parseApiError(mcqQuery.error).message
                    : "Could not load question details."}
                </span>
                <Button
                  type="button"
                  variant="outline"
                  size="xs"
                  className="gap-1 rounded-lg bg-background text-foreground"
                  onClick={() => void mcqQuery.refetch()}
                >
                  <RefreshCwIcon className="size-3" />
                  Retry
                </Button>
              </AlertDescription>
            </Alert>
          ) : (
            <>
              {mcq.usedInPublishedAssessment && (
                <Alert className="rounded-2xl border-amber-500/40 bg-amber-500/10">
                  <LockIcon className="text-amber-600 dark:text-amber-400" />
                  <AlertDescription>
                    Used in a published assessment. Editing and deletion are
                    disabled, though you can duplicate or archive it.
                  </AlertDescription>
                </Alert>
              )}

              <section className="space-y-2">
                <h3 className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                  Prompt
                </h3>
                <div className="rounded-2xl border border-border/70 bg-muted/20 p-4">
                  <MarkdownRenderer content={mcq.promptMarkdown} />
                </div>
              </section>

              <section className="space-y-2.5">
                <h3 className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                  Options ({sortedOptions.length})
                </h3>
                <div className="space-y-2.5">
                  {sortedOptions.map((option, index) => {
                    const letter = OPTION_LETTERS[index] ?? String(index + 1)
                    return (
                      <div
                        key={option.id}
                        className={cn(
                          "flex items-start gap-3 rounded-2xl border px-4 py-3",
                          option.correct
                            ? "border-emerald-500/50 bg-emerald-500/8"
                            : "border-border/70 bg-background/60",
                        )}
                      >
                        <Badge
                          variant={option.correct ? "default" : "outline"}
                          className={cn(
                            "mt-0.5 shrink-0 font-mono text-xs",
                            option.correct && "bg-emerald-600 text-white",
                          )}
                        >
                          {letter}
                        </Badge>
                        <div className="min-w-0 flex-1">
                          <MarkdownRenderer
                            content={option.labelMarkdown}
                            variant="compact"
                          />
                        </div>
                        {option.correct && (
                          <CheckCircle2Icon
                            aria-label="Correct option"
                            className="mt-0.5 size-4 shrink-0 text-emerald-600 dark:text-emerald-400"
                          />
                        )}
                      </div>
                    )
                  })}
                </div>
              </section>

              {mcq.explanationMarkdown && mcq.explanationMarkdown.trim() && (
                <section className="space-y-2">
                  <h3 className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
                    Explanation
                  </h3>
                  <div className="rounded-2xl border border-border/70 bg-muted/20 p-4">
                    <MarkdownRenderer content={mcq.explanationMarkdown} />
                  </div>
                </section>
              )}
            </>
          )}
        </div>

        <DialogFooter className="shrink-0 border-t border-border/70 bg-muted/20 px-6 py-3.5">
          <div className="flex w-full flex-wrap items-center justify-between gap-2">
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="rounded-xl"
              onClick={() => onOpenChange(false)}
            >
              Close
            </Button>

            {mcq && (
              <div className="flex flex-wrap items-center gap-2">
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  className="gap-1.5 rounded-xl"
                  onClick={() => {
                    onOpenChange(false)
                    onDuplicate(toSummary(mcq))
                  }}
                >
                  <CopyIcon className="size-3.5" />
                  Duplicate
                </Button>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  disabled={mcq.usedInPublishedAssessment}
                  className="gap-1.5 rounded-xl"
                  onClick={() => {
                    onOpenChange(false)
                    onEdit(mcq)
                  }}
                >
                  <PencilIcon className="size-3.5" />
                  Edit
                </Button>
                <Button
                  type="button"
                  variant="destructive"
                  size="sm"
                  disabled={mcq.usedInPublishedAssessment}
                  className="gap-1.5 rounded-xl"
                  onClick={() => {
                    onOpenChange(false)
                    onRequestDelete(toSummary(mcq))
                  }}
                >
                  <Trash2Icon className="size-3.5" />
                  Delete
                </Button>
              </div>
            )}
          </div>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
