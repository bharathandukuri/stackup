import {
  AlertCircleIcon,
  CheckCircle2Icon,
  SendIcon,
  XCircleIcon,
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
import type { DraftAssessmentQuestionItem } from "@/features/assessments/components/assessment-questions-editor"
import type { ResultReleasePolicy } from "@/features/assessments/types/assessment"
import { evaluatePublishReadiness } from "@/features/assessments/utils/assessment-schedule"
import { summarizeQuestionPrompt } from "@/features/assessments/utils/question-prompt"

export interface AssessmentPublishChecklistProps {
  startsAt: string | null
  endsAt: string | null
  durationMinutes: number
  resultReleasePolicy?: ResultReleasePolicy
  resultsReleaseAt?: string | null
  questions: readonly DraftAssessmentQuestionItem[]
  hasUnsavedChanges: boolean
  isDraftPersisted: boolean
  isBusy: boolean
  onRequestPublish: () => void
}

export function AssessmentPublishChecklist({
  startsAt,
  endsAt,
  durationMinutes,
  resultReleasePolicy,
  resultsReleaseAt,
  questions,
  hasUnsavedChanges,
  isDraftPersisted,
  isBusy,
  onRequestPublish,
}: AssessmentPublishChecklistProps) {
  const nonPublishedItems = questions
    .map((q, index) => ({
      order: index + 1,
      mcqId: q.mcqId,
      status: q.sourceMcqStatus,
      summary: summarizeQuestionPrompt(q.promptMarkdown, 56),
    }))
    .filter((item) => item.status !== "PUBLISHED")

  const readiness = evaluatePublishReadiness({
    startsAt,
    endsAt,
    durationMinutes,
    questionCount: questions.length,
    hasUnpublishedQuestions: nonPublishedItems.length > 0,
    resultReleasePolicy,
    resultsReleaseAt,
  })

  const checklistItems = [
    {
      id: "saved",
      ok: isDraftPersisted && !hasUnsavedChanges,
      label: !isDraftPersisted
        ? "Save draft before publishing"
        : hasUnsavedChanges
          ? "Unsaved draft changes (save first)"
          : "All draft changes saved",
    },
    {
      id: "dates",
      ok: readiness.hasBothDates && readiness.startsBeforeEnds,
      label: !readiness.hasBothDates
        ? "Start and end times are set"
        : readiness.startsBeforeEnds
          ? "Start time is before end time"
          : "End time must be after start time",
    },
    {
      id: "future",
      ok: readiness.endsAtInFuture,
      label: readiness.endsAtInFuture
        ? "End time is in the future"
        : "End time must be in the future",
    },
    {
      id: "window",
      ok: readiness.windowCoversDuration,
      label:
        readiness.windowMinutes !== null
          ? `Schedule window (${readiness.windowMinutes} min) covers duration (${durationMinutes} min)`
          : `Schedule window must cover duration (${durationMinutes} min)`,
    },
    {
      id: "questions",
      ok: readiness.hasQuestions,
      label: readiness.hasQuestions
        ? `At least 1 question (${questions.length} selected)`
        : "Add at least 1 question",
    },
    {
      id: "published-mcqs",
      ok: readiness.hasNoUnpublishedQuestions,
      label: readiness.hasNoUnpublishedQuestions
        ? "All selected MCQs are published"
        : `${nonPublishedItems.length} question${nonPublishedItems.length === 1 ? " is" : "s are"} not published`,
    },
    ...(resultReleasePolicy === "SCHEDULED_AT"
      ? [
          {
            id: "release-schedule",
            ok: readiness.hasValidReleaseSchedule,
            label: readiness.hasValidReleaseSchedule
              ? "Result release time is valid"
              : "Result release time must be at or after end time",
          },
        ]
      : []),
  ]

  const publishDisabled = !isDraftPersisted || hasUnsavedChanges || isBusy

  return (
    <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
      <CardHeader className="flex flex-row flex-wrap items-center justify-between gap-3">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-2">
            <CardTitle className="text-base">Pre-Publish Checklist</CardTitle>
            <Badge
              variant={
                readiness.canPublish && isDraftPersisted && !hasUnsavedChanges
                  ? "default"
                  : "outline"
              }
            >
              {readiness.canPublish && isDraftPersisted && !hasUnsavedChanges
                ? "Ready to publish"
                : "Needs attention"}
            </Badge>
          </div>
          <CardDescription>
            Required checks before publishing.
          </CardDescription>
        </div>

        <Button
          type="button"
          size="sm"
          disabled={publishDisabled}
          title={
            !isDraftPersisted
              ? "Save draft before publishing"
              : hasUnsavedChanges
                ? "Save your changes before publishing"
                : undefined
          }
          className="gap-1.5 rounded-xl"
          onClick={onRequestPublish}
        >
          <SendIcon className="size-3.5" />
          Publish assessment
        </Button>
      </CardHeader>

      <CardContent className="space-y-3">
        <ul className="grid gap-2 sm:grid-cols-2">
          {checklistItems.map((entry) => (
            <li
              key={entry.id}
              className={cn(
                "flex items-start gap-2 rounded-xl border px-3 py-2 text-xs",
                entry.ok
                  ? "border-emerald-500/30 bg-emerald-500/5 text-foreground"
                  : "border-amber-500/40 bg-amber-500/8 text-foreground",
              )}
            >
              {entry.ok ? (
                <CheckCircle2Icon className="mt-0.5 size-3.5 shrink-0 text-emerald-600 dark:text-emerald-400" />
              ) : (
                <XCircleIcon className="mt-0.5 size-3.5 shrink-0 text-amber-600 dark:text-amber-400" />
              )}
              <span>{entry.label}</span>
            </li>
          ))}
        </ul>

        {nonPublishedItems.length > 0 && (
          <Alert className="rounded-xl border-amber-500/40 bg-amber-500/10">
            <AlertCircleIcon className="text-amber-600 dark:text-amber-400" />
            <AlertTitle>Publish blocked by non-published MCQs</AlertTitle>
            <AlertDescription>
              <ul className="mt-1 list-disc space-y-0.5 pl-4 text-xs">
                {nonPublishedItems.map((item) => (
                  <li key={item.mcqId}>
                    <strong>Q{item.order}</strong> ({item.status}):{" "}
                    {item.summary}
                  </li>
                ))}
              </ul>
            </AlertDescription>
          </Alert>
        )}
      </CardContent>
    </Card>
  )
}
