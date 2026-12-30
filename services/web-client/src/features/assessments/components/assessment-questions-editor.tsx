import { useMemo, useState } from "react"
import {
  AlertTriangleIcon,
  ArrowDownIcon,
  ArrowUpIcon,
  ChevronDownIcon,
  ChevronUpIcon,
  PlusIcon,
  Trash2Icon,
} from "lucide-react"
import { cn } from "cn"
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { Field, FieldError, FieldLabel } from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import { MarkdownRenderer } from "@/components/ui/markdown-renderer"
import { AssessmentMcqPickerDialog } from "@/features/assessments/components/assessment-mcq-picker-dialog"
import { assessmentQuestionItemSchema } from "@/features/assessments/schemas/assessment-schemas"
import type {
  McqDifficulty,
  McqSelectionMode,
  McqStatus,
  McqSummary,
} from "@/features/mcqs/types/mcq"

export interface DraftAssessmentQuestionItem {
  mcqId: string
  promptMarkdown: string
  difficulty: McqDifficulty
  selectionMode: McqSelectionMode
  sourceMcqStatus: McqStatus
  marks: number
  negativeMarks: number
  optionCount: number
}

export interface AssessmentQuestionsEditorProps {
  items: DraftAssessmentQuestionItem[]
  showValidationErrors: boolean
  disabled?: boolean
  onChange: (nextItems: DraftAssessmentQuestionItem[]) => void
}

function summarizePrompt(markdown: string): string {
  const plain = markdown
    .replace(/!\[[^\]]*\]\([^)]*\)/g, " [Image] ")
    .replace(/<img\b[^>]*>/gi, " [Image] ")
    .replace(/```[\s\S]*?```/g, " [Code] ")
    .replace(/`([^`]*)`/g, "$1")
    .replace(/<[^>]+>/g, " ")
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/[*_~>]+/g, "")
    .replace(/\s+/g, " ")
    .trim()
  return plain || "Question"
}

export function formatMarksTotal(items: readonly DraftAssessmentQuestionItem[]): string {
  const total = items.reduce(
    (sum, item) => sum + (Number.isFinite(item.marks) && item.marks > 0 ? item.marks : 0),
    0,
  )
  return Number.isInteger(total) ? String(total) : total.toFixed(2).replace(/\.?0+$/, "")
}

export function validateQuestionItems(
  items: readonly DraftAssessmentQuestionItem[],
): Map<string, { marks?: string; negativeMarks?: string }> {
  const map = new Map<string, { marks?: string; negativeMarks?: string }>()
  for (const item of items) {
    const parsed = assessmentQuestionItemSchema.safeParse({
      mcqId: item.mcqId,
      marks: item.marks,
      negativeMarks: item.negativeMarks,
    })
    if (!parsed.success) {
      const entry: { marks?: string; negativeMarks?: string } = {}
      for (const issue of parsed.error.issues) {
        if (issue.path[0] === "marks" && !entry.marks) {
          entry.marks = issue.message
        } else if (issue.path[0] === "negativeMarks" && !entry.negativeMarks) {
          entry.negativeMarks = issue.message
        }
      }
      map.set(item.mcqId, entry)
    }
  }
  return map
}

export function AssessmentQuestionsEditor({
  items,
  showValidationErrors,
  disabled,
  onChange,
}: AssessmentQuestionsEditorProps) {
  const [pickerOpen, setPickerOpen] = useState(false)
  const [expandedIds, setExpandedIds] = useState<Set<string>>(() => new Set())

  const alreadyAddedIds = useMemo(
    () => new Set(items.map((item) => item.mcqId)),
    [items],
  )

  const unpublishedCount = useMemo(
    () => items.filter((item) => item.sourceMcqStatus !== "PUBLISHED").length,
    [items],
  )

  const itemErrors = useMemo(() => validateQuestionItems(items), [items])
  const totalMarksDisplay = useMemo(() => formatMarksTotal(items), [items])

  const handleAddFromPicker = (selected: McqSummary[]) => {
    const existing = new Set(items.map((item) => item.mcqId))
    const additions: DraftAssessmentQuestionItem[] = []
    for (const mcq of selected) {
      if (existing.has(mcq.id)) {
        continue
      }
      existing.add(mcq.id)
      additions.push({
        mcqId: mcq.id,
        promptMarkdown: mcq.promptMarkdown,
        difficulty: mcq.difficulty,
        selectionMode: mcq.selectionMode,
        sourceMcqStatus: mcq.status,
        marks: 1,
        negativeMarks: 0,
        optionCount: mcq.optionCount,
      })
    }
    if (additions.length > 0) {
      onChange([...items, ...additions])
    }
  }

  const handleMove = (index: number, delta: -1 | 1) => {
    const targetIndex = index + delta
    if (targetIndex < 0 || targetIndex >= items.length) {
      return
    }
    const next = [...items]
    const [moved] = next.splice(index, 1)
    next.splice(targetIndex, 0, moved)
    onChange(next)
  }

  const handleRemove = (index: number) => {
    onChange(items.filter((_, i) => i !== index))
  }

  const handleMarksChange = (
    index: number,
    field: "marks" | "negativeMarks",
    raw: string,
  ) => {
    const numeric = raw === "" ? Number.NaN : Number(raw)
    const next = items.map((item, i) =>
      i === index ? { ...item, [field]: numeric } : item,
    )
    onChange(next)
  }

  const toggleExpand = (mcqId: string) => {
    setExpandedIds((prev) => {
      const next = new Set(prev)
      if (next.has(mcqId)) {
        next.delete(mcqId)
      } else {
        next.add(mcqId)
      }
      return next
    })
  }

  return (
    <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
      <CardHeader className="flex flex-row flex-wrap items-center justify-between gap-3">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <CardTitle className="text-base">Questions &amp; Marks</CardTitle>
            <Badge variant="secondary" className="tabular-nums">
              {items.length} {items.length === 1 ? "question" : "questions"}
            </Badge>
            <Badge variant="outline" className="tabular-nums">
              Total marks: {totalMarksDisplay}
            </Badge>
            {unpublishedCount > 0 && (
              <Badge
                variant="outline"
                className="gap-1 border-amber-500/50 text-amber-700 dark:text-amber-400"
              >
                <AlertTriangleIcon className="size-3" />
                {unpublishedCount} non-published
              </Badge>
            )}
          </div>
          <CardDescription>
            Add published MCQs, set marks and negative marks, and order questions
            using Up/Down controls.
          </CardDescription>
        </div>

        <Button
          type="button"
          variant="outline"
          size="sm"
          disabled={disabled}
          className="gap-1.5 rounded-xl"
          onClick={() => setPickerOpen(true)}
        >
          <PlusIcon className="size-4" />
          Add MCQs
        </Button>
      </CardHeader>

      <CardContent className="space-y-4">
        {unpublishedCount > 0 && (
          <Alert className="rounded-2xl border-amber-500/40 bg-amber-500/10">
            <AlertTriangleIcon className="text-amber-600 dark:text-amber-400" />
            <AlertTitle>Non-published questions in draft</AlertTitle>
            <AlertDescription>
              {unpublishedCount}{" "}
              {unpublishedCount === 1 ? "question has" : "questions have"} moved
              to Draft or Archived status. Publish{" "}
              {unpublishedCount === 1 ? "it" : "them"} or remove{" "}
              {unpublishedCount === 1 ? "it" : "them"} before publishing this
              assessment.
            </AlertDescription>
          </Alert>
        )}

        {items.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-border/80 bg-muted/15 px-6 py-10 text-center">
            <p className="text-sm font-medium text-foreground">
              No questions added yet
            </p>
            <p className="mt-1 text-xs text-muted-foreground">
              Click Add MCQs to pick published questions for this assessment.
            </p>
          </div>
        ) : (
          <div className="space-y-3">
            {items.map((item, index) => {
              const isNonPublished = item.sourceMcqStatus !== "PUBLISHED"
              const errors = itemErrors.get(item.mcqId)
              const isExpanded = expandedIds.has(item.mcqId)
              const marksInvalid = Boolean(errors?.marks && showValidationErrors)
              const negInvalid = Boolean(
                errors?.negativeMarks && showValidationErrors,
              )

              return (
                <div
                  key={item.mcqId}
                  className={cn(
                    "space-y-3 rounded-2xl border bg-background/70 p-4",
                    isNonPublished
                      ? "border-amber-500/50 bg-amber-500/5"
                      : "border-border/75",
                  )}
                >
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0 flex-1 space-y-1.5">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <Badge variant="outline" className="font-mono text-xs">
                          Q{index + 1}
                        </Badge>
                        <Badge variant="secondary" className="text-[11px]">
                          {item.difficulty}
                        </Badge>
                        <Badge variant="outline" className="text-[11px] font-normal">
                          {item.selectionMode === "MULTI"
                            ? "Multi-select"
                            : "Single choice"}
                        </Badge>
                        {isNonPublished ? (
                          <Badge
                            variant="outline"
                            className="gap-1 border-amber-500/60 text-[11px] text-amber-700 dark:text-amber-400"
                          >
                            <AlertTriangleIcon className="size-3" />
                            {item.sourceMcqStatus} MCQ
                          </Badge>
                        ) : (
                          <Badge variant="outline" className="text-[11px] font-normal">
                            PUBLISHED
                          </Badge>
                        )}
                      </div>

                      <p className="text-sm font-medium text-foreground">
                        {summarizePrompt(item.promptMarkdown)}
                      </p>
                    </div>

                    <div className="flex shrink-0 flex-wrap items-center gap-1">
                      <Button
                        type="button"
                        variant="ghost"
                        size="xs"
                        className="gap-1 rounded-lg text-muted-foreground"
                        onClick={() => toggleExpand(item.mcqId)}
                      >
                        {isExpanded ? (
                          <>
                            <ChevronUpIcon className="size-3.5" />
                            Hide
                          </>
                        ) : (
                          <>
                            <ChevronDownIcon className="size-3.5" />
                            Preview
                          </>
                        )}
                      </Button>
                      <Button
                        type="button"
                        variant="outline"
                        size="icon-xs"
                        disabled={disabled || index === 0}
                        aria-label={`Move question ${index + 1} up`}
                        onClick={() => handleMove(index, -1)}
                      >
                        <ArrowUpIcon className="size-3.5" />
                      </Button>
                      <Button
                        type="button"
                        variant="outline"
                        size="icon-xs"
                        disabled={disabled || index === items.length - 1}
                        aria-label={`Move question ${index + 1} down`}
                        onClick={() => handleMove(index, 1)}
                      >
                        <ArrowDownIcon className="size-3.5" />
                      </Button>
                      <Button
                        type="button"
                        variant="ghost"
                        size="icon-xs"
                        disabled={disabled}
                        aria-label={`Remove question ${index + 1}`}
                        className="text-muted-foreground hover:text-destructive"
                        onClick={() => handleRemove(index)}
                      >
                        <Trash2Icon className="size-3.5" />
                      </Button>
                    </div>
                  </div>

                  {isExpanded && (
                    <div className="rounded-xl border border-border/70 bg-muted/20 p-3">
                      <MarkdownRenderer
                        content={item.promptMarkdown}
                        variant="compact"
                      />
                    </div>
                  )}

                  <div className="grid max-w-md grid-cols-2 gap-3">
                    <Field data-invalid={marksInvalid}>
                      <FieldLabel htmlFor={`q-marks-${item.mcqId}`}>
                        Marks *
                      </FieldLabel>
                      <Input
                        id={`q-marks-${item.mcqId}`}
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0.01"
                        disabled={disabled}
                        aria-invalid={marksInvalid}
                        value={Number.isNaN(item.marks) ? "" : item.marks}
                        onChange={(event) =>
                          handleMarksChange(index, "marks", event.target.value)
                        }
                        className="h-9 rounded-xl tabular-nums"
                      />
                      {marksInvalid && (
                        <FieldError errors={[{ message: errors?.marks }]} />
                      )}
                    </Field>

                    <Field data-invalid={negInvalid}>
                      <FieldLabel htmlFor={`q-neg-marks-${item.mcqId}`}>
                        Negative marks
                      </FieldLabel>
                      <Input
                        id={`q-neg-marks-${item.mcqId}`}
                        type="number"
                        inputMode="decimal"
                        step="0.01"
                        min="0"
                        disabled={disabled}
                        aria-invalid={negInvalid}
                        value={
                          Number.isNaN(item.negativeMarks)
                            ? ""
                            : item.negativeMarks
                        }
                        onChange={(event) =>
                          handleMarksChange(
                            index,
                            "negativeMarks",
                            event.target.value,
                          )
                        }
                        className="h-9 rounded-xl tabular-nums"
                      />
                      {negInvalid && (
                        <FieldError
                          errors={[{ message: errors?.negativeMarks }]}
                        />
                      )}
                    </Field>
                  </div>
                </div>
              )
            })}
          </div>
        )}
      </CardContent>

      <AssessmentMcqPickerDialog
        open={pickerOpen}
        alreadyAddedMcqIds={alreadyAddedIds}
        onOpenChange={setPickerOpen}
        onAddQuestions={handleAddFromPicker}
      />
    </Card>
  )
}
