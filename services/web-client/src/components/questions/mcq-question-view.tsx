import { CheckIcon, EraserIcon } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import type {
  McqAnswerPayload,
  SanitizedQuestion,
} from "@/features/attempts/types/attempt"
import { cn } from "@/lib/utils"

export interface McqQuestionViewProps {
  question: SanitizedQuestion
  value: McqAnswerPayload | undefined
  onChange: (next: McqAnswerPayload) => void
  disabled?: boolean
}

export function McqQuestionView({
  question,
  value,
  onChange,
  disabled = false,
}: McqQuestionViewProps) {
  const selectedIds = value?.selectedOptionIds ?? []
  const isSingle = question.selectionMode === "SINGLE"

  const toggleOption = (optionId: string) => {
    if (disabled) {
      return
    }
    if (isSingle) {
      const alreadySelected = selectedIds.includes(optionId)
      onChange({
        selectedOptionIds: alreadySelected ? [] : [optionId],
      })
      return
    }

    const exists = selectedIds.includes(optionId)
    const nextIds = exists
      ? selectedIds.filter((id) => id !== optionId)
      : [...selectedIds, optionId]
    onChange({ selectedOptionIds: nextIds })
  }

  const clearSelection = () => {
    if (disabled || selectedIds.length === 0) {
      return
    }
    onChange({ selectedOptionIds: [] })
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <Badge variant="secondary" className="font-mono text-xs">
            Q{question.questionOrder + 1}
          </Badge>
          <Badge variant="outline" className="text-xs">
            {isSingle ? "Single choice" : "Multiple choice"}
          </Badge>
          <Badge variant="outline" className="text-xs tabular-nums">
            +{question.marks} marks
          </Badge>
          {question.negativeMarks > 0 && (
            <Badge
              variant="outline"
              className="border-amber-500/40 text-xs text-amber-600 tabular-nums dark:text-amber-400"
            >
              -{question.negativeMarks} wrong
            </Badge>
          )}
        </div>

        {selectedIds.length > 0 && (
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="h-7 gap-1.5 text-xs text-muted-foreground"
            disabled={disabled}
            onClick={clearSelection}
          >
            <EraserIcon className="size-3.5" />
            Clear selection
          </Button>
        )}
      </div>

      <div className="rounded-2xl border border-border/70 bg-background/70 p-4 sm:p-5">
        <MarkdownRenderer content={question.promptMarkdown} />
      </div>

      <div
        role={isSingle ? "radiogroup" : "group"}
        aria-label={`Options for question ${question.questionOrder + 1}`}
        className="space-y-2.5"
      >
        {question.options.map((option, idx) => {
          const isSelected = selectedIds.includes(option.optionSnapshotId)
          const letter = String.fromCharCode(65 + idx)

          return (
            <button
              key={option.optionSnapshotId}
              type="button"
              role={isSingle ? "radio" : "checkbox"}
              aria-checked={isSelected}
              disabled={disabled}
              onClick={() => toggleOption(option.optionSnapshotId)}
              className={cn(
                "flex w-full items-start gap-3 rounded-2xl border p-3.5 text-left transition-colors",
                isSelected
                  ? "border-primary bg-primary/8 ring-1 ring-primary/30"
                  : "border-border/70 bg-card/70 hover:border-border hover:bg-muted/40",
                disabled && "cursor-not-allowed opacity-60",
              )}
            >
              <span
                className={cn(
                  "mt-0.5 flex size-6 shrink-0 items-center justify-center border text-xs font-semibold transition-colors",
                  isSingle ? "rounded-full" : "rounded-md",
                  isSelected
                    ? "border-primary bg-primary text-primary-foreground"
                    : "border-border/80 bg-background text-muted-foreground",
                )}
              >
                {isSelected ? <CheckIcon className="size-3.5" /> : letter}
              </span>
              <div className="min-w-0 flex-1 text-sm">
                <MarkdownRenderer content={option.labelMarkdown} />
              </div>
            </button>
          )
        })}
      </div>
    </div>
  )
}
