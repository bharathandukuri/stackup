import { useCallback, useEffect, useMemo, useRef, useState } from "react"
import { useBlocker } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  InfoIcon,
  RefreshCwIcon,
  SendIcon,
} from "lucide-react"
import { useAppForm } from "@/components/form"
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
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { Field, FieldError, FieldLabel } from "@/components/ui/field"
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group"
import { Spinner } from "@/components/ui/spinner"
import { Textarea } from "@/components/ui/textarea"
import { AssessmentPublishChecklist } from "@/features/assessments/components/assessment-publish-checklist"
import {
  AssessmentQuestionsEditor,
  type DraftAssessmentQuestionItem,
  validateQuestionItems,
} from "@/features/assessments/components/assessment-questions-editor"
import {
  AssessmentScheduleFields,
  BoundDateTimePicker,
} from "@/features/assessments/components/assessment-schedule-fields"
import {
  useCreateAssessmentMutation,
  usePublishAssessmentMutation,
  useReplaceAssessmentQuestionsMutation,
  useUpdateAssessmentMutation,
} from "@/features/assessments/hooks/use-assessments-queries"
import {
  assessmentFormSchema,
  type AssessmentFormValues,
} from "@/features/assessments/schemas/assessment-schemas"
import type {
  AssessmentDetail,
  AssessmentQuestionItemInput,
  ResultReleasePolicy,
} from "@/features/assessments/types/assessment"
import { getLocalTimeZone } from "@/features/assessments/utils/assessment-schedule"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

interface NormalizedDetails {
  title: string
  description: string | null
  instructionsMarkdown: string | null
  durationMinutes: number
  startsAt: string | null
  endsAt: string | null
  resultReleasePolicy: ResultReleasePolicy
  resultsReleaseAt: string | null
}

interface PersistedBaseline {
  id: string
  lockVersion: number
  details: NormalizedDetails
  questions: AssessmentQuestionItemInput[]
}

function normalizeDetails(values: AssessmentFormValues): NormalizedDetails {
  const trimmedDesc = values.description.trim()
  return {
    title: values.title.trim(),
    description: trimmedDesc.length > 0 ? trimmedDesc : null,
    instructionsMarkdown:
      values.instructionsMarkdown.trim().length > 0
        ? values.instructionsMarkdown
        : null,
    durationMinutes: values.durationMinutes,
    startsAt: values.startsAt,
    endsAt: values.endsAt,
    resultReleasePolicy: values.resultReleasePolicy,
    resultsReleaseAt:
      values.resultReleasePolicy === "SCHEDULED_AT"
        ? values.resultsReleaseAt
        : null,
  }
}

function sameInstant(a: string | null, b: string | null): boolean {
  if (a === b) {
    return true
  }
  if (!a || !b) {
    return false
  }
  const ta = Date.parse(a)
  const tb = Date.parse(b)
  return Number.isFinite(ta) && Number.isFinite(tb) && ta === tb
}

function areDetailsEqual(a: NormalizedDetails, b: NormalizedDetails): boolean {
  return (
    a.title === b.title &&
    a.description === b.description &&
    a.instructionsMarkdown === b.instructionsMarkdown &&
    a.durationMinutes === b.durationMinutes &&
    sameInstant(a.startsAt, b.startsAt) &&
    sameInstant(a.endsAt, b.endsAt) &&
    a.resultReleasePolicy === b.resultReleasePolicy &&
    sameInstant(a.resultsReleaseAt, b.resultsReleaseAt)
  )
}

function normalizeQuestions(
  items: readonly { mcqId: string; marks: number; negativeMarks: number }[],
): AssessmentQuestionItemInput[] {
  return items.map((item) => ({
    mcqId: item.mcqId,
    marks: Number(item.marks),
    negativeMarks: Number(item.negativeMarks),
  }))
}

function areQuestionsEqual(
  a: readonly AssessmentQuestionItemInput[],
  b: readonly AssessmentQuestionItemInput[],
): boolean {
  if (a.length !== b.length) {
    return false
  }
  for (let i = 0; i < a.length; i++) {
    if (
      a[i].mcqId !== b[i].mcqId ||
      a[i].marks !== b[i].marks ||
      a[i].negativeMarks !== b[i].negativeMarks
    ) {
      return false
    }
  }
  return true
}

function buildInitialValues(
  mode: "create" | "edit",
  initialAssessment?: AssessmentDetail | null,
): AssessmentFormValues {
  if (mode === "edit" && initialAssessment) {
    return {
      title: initialAssessment.title,
      description: initialAssessment.description ?? "",
      instructionsMarkdown: initialAssessment.instructionsMarkdown ?? "",
      durationMinutes: initialAssessment.durationMinutes,
      startsAt: initialAssessment.startsAt,
      endsAt: initialAssessment.endsAt,
      resultReleasePolicy:
        initialAssessment.resultReleasePolicy ?? "AFTER_WINDOW_ENDS",
      resultsReleaseAt: initialAssessment.resultsReleaseAt ?? null,
    }
  }
  return {
    title: "",
    description: "",
    instructionsMarkdown: "",
    durationMinutes: 60,
    startsAt: null,
    endsAt: null,
    resultReleasePolicy: "AFTER_WINDOW_ENDS",
    resultsReleaseAt: null,
  }
}

function mapQuestionsFromDetail(
  detail?: AssessmentDetail | null,
): DraftAssessmentQuestionItem[] {
  if (!detail) {
    return []
  }
  return [...detail.questions]
    .sort((a, b) => a.questionOrder - b.questionOrder)
    .map((q) => ({
      mcqId: q.sourceMcqId,
      promptMarkdown: q.promptMarkdown,
      difficulty: q.difficulty,
      selectionMode: q.selectionMode,
      sourceMcqStatus: q.sourceMcqStatus,
      marks: Number(q.marks),
      negativeMarks: Number(q.negativeMarks),
      optionCount: q.options.length,
    }))
}

function toBaseline(detail: AssessmentDetail): PersistedBaseline {
  const sortedQuestions = [...detail.questions].sort(
    (a, b) => a.questionOrder - b.questionOrder,
  )
  return {
    id: detail.id,
    lockVersion: detail.lockVersion,
    details: {
      title: detail.title.trim(),
      description: detail.description?.trim() ? detail.description.trim() : null,
      instructionsMarkdown:
        detail.instructionsMarkdown && detail.instructionsMarkdown.trim().length > 0
          ? detail.instructionsMarkdown
          : null,
      durationMinutes: detail.durationMinutes,
      startsAt: detail.startsAt,
      endsAt: detail.endsAt,
      resultReleasePolicy: detail.resultReleasePolicy ?? "AFTER_WINDOW_ENDS",
      resultsReleaseAt: detail.resultsReleaseAt ?? null,
    },
    questions: sortedQuestions.map((q) => ({
      mcqId: q.sourceMcqId,
      marks: Number(q.marks),
      negativeMarks: Number(q.negativeMarks),
    })),
  }
}

export interface AssessmentFormProps {
  mode: "create" | "edit"
  initialAssessment?: AssessmentDetail | null
  onReloadLatest?: () => Promise<void> | void
  onSuccess?: (saved: AssessmentDetail) => Promise<void> | void
  onPublished?: (published: AssessmentDetail) => Promise<void> | void
  onCancel?: () => void
}

export function AssessmentForm({
  mode,
  initialAssessment,
  onReloadLatest,
  onSuccess,
  onPublished,
  onCancel,
}: AssessmentFormProps) {
  const createMutation = useCreateAssessmentMutation()
  const updateMutation = useUpdateAssessmentMutation()
  const replaceQuestionsMutation = useReplaceAssessmentQuestionsMutation()
  const publishMutation = usePublishAssessmentMutation()

  const browserTimeZone = useMemo(() => getLocalTimeZone(), [])

  const initialBaseline = useMemo(
    () => (mode === "edit" && initialAssessment ? toBaseline(initialAssessment) : null),
    [initialAssessment, mode],
  )

  const [persistedBaseline, setPersistedBaseline] =
    useState<PersistedBaseline | null>(initialBaseline)
  const persistedBaselineRef = useRef<PersistedBaseline | null>(initialBaseline)

  const [questions, setQuestions] = useState<DraftAssessmentQuestionItem[]>(() =>
    mode === "edit" ? mapQuestionsFromDetail(initialAssessment) : [],
  )
  const questionsRef = useRef<DraftAssessmentQuestionItem[]>(questions)
  useEffect(() => {
    questionsRef.current = questions
  }, [questions])

  const [showQuestionValidation, setShowQuestionValidation] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [errorTitle, setErrorTitle] = useState<string>("Save failed")
  const [partialSaveNote, setPartialSaveNote] = useState<string | null>(null)
  const [showReloadAction, setShowReloadAction] = useState(false)
  const [confirmReloadOpen, setConfirmReloadOpen] = useState(false)
  const [confirmPublishOpen, setConfirmPublishOpen] = useState(false)

  const bypassBlockerRef = useRef(false)
  const internalSignatureRef = useRef<string | null>(
    mode === "edit" && initialAssessment
      ? `${initialAssessment.id}:${initialAssessment.lockVersion}`
      : null,
  )
  const forceReloadRef = useRef(false)

  const defaultValues = useMemo(
    () =>
      persistedBaseline
        ? {
            title: persistedBaseline.details.title,
            description: persistedBaseline.details.description ?? "",
            instructionsMarkdown:
              persistedBaseline.details.instructionsMarkdown ?? "",
            durationMinutes: persistedBaseline.details.durationMinutes,
            startsAt: persistedBaseline.details.startsAt,
            endsAt: persistedBaseline.details.endsAt,
            resultReleasePolicy: persistedBaseline.details.resultReleasePolicy,
            resultsReleaseAt: persistedBaseline.details.resultsReleaseAt,
          }
        : buildInitialValues(mode, initialAssessment),
    [initialAssessment, mode, persistedBaseline],
  )

  const form = useAppForm({
    defaultValues,
    validators: {
      onSubmit: assessmentFormSchema,
    },
    onSubmit: async ({ value }) => {
      const currentQuestions = questionsRef.current
      const qErrors = validateQuestionItems(currentQuestions)
      if (qErrors.size > 0) {
        setShowQuestionValidation(true)
        setSubmitError("Please fix the highlighted question marks.")
        return
      }

      setSubmitError(null)
      setPartialSaveNote(null)
      setShowReloadAction(false)

      const normalizedDetails = normalizeDetails(value)
      const normalizedQuestions = normalizeQuestions(currentQuestions)
      const wasUncreated = persistedBaselineRef.current === null
      let activeBaseline = persistedBaselineRef.current
      let detailsSavedThisAttempt = false
      let latestDetailResult: AssessmentDetail | null = null

      try {
        if (!activeBaseline) {
          const created = await createMutation.mutateAsync(normalizedDetails)
          const nextBaseline = toBaseline(created)
          persistedBaselineRef.current = nextBaseline
          setPersistedBaseline(nextBaseline)
          internalSignatureRef.current = `${created.id}:${created.lockVersion}`
          activeBaseline = nextBaseline
          latestDetailResult = created
          detailsSavedThisAttempt = true
        } else if (!areDetailsEqual(normalizedDetails, activeBaseline.details)) {
          const updated = await updateMutation.mutateAsync({
            assessmentId: activeBaseline.id,
            input: {
              ...normalizedDetails,
              lockVersion: activeBaseline.lockVersion,
            },
          })
          const nextBaseline: PersistedBaseline = {
            ...toBaseline(updated),
            // Preserve server's prior question baseline so dirty question edits stay pending!
            questions: activeBaseline.questions,
          }
          persistedBaselineRef.current = nextBaseline
          setPersistedBaseline(nextBaseline)
          internalSignatureRef.current = `${updated.id}:${updated.lockVersion}`
          activeBaseline = nextBaseline
          latestDetailResult = updated
          detailsSavedThisAttempt = true
        }

        const questionsNeedSave = !areQuestionsEqual(
          normalizedQuestions,
          activeBaseline.questions,
        )

        let finalResult = latestDetailResult
        if (questionsNeedSave) {
          const updatedWithQuestions =
            await replaceQuestionsMutation.mutateAsync({
              assessmentId: activeBaseline.id,
              input: {
                lockVersion: activeBaseline.lockVersion,
                questions: normalizedQuestions,
              },
            })
          const nextBaseline = toBaseline(updatedWithQuestions)
          persistedBaselineRef.current = nextBaseline
          setPersistedBaseline(nextBaseline)
          internalSignatureRef.current = `${updatedWithQuestions.id}:${updatedWithQuestions.lockVersion}`
          const nextQs = mapQuestionsFromDetail(updatedWithQuestions)
          questionsRef.current = nextQs
          setQuestions(nextQs)
          finalResult = updatedWithQuestions
        }

        setShowQuestionValidation(false)
        setPartialSaveNote(null)
        bypassBlockerRef.current = true
        try {
          if (finalResult) {
            form.reset(buildInitialValues("edit", finalResult))
            notify.success(
              wasUncreated ? "Assessment created" : "Draft saved",
              {
                description: "Your assessment draft has been saved.",
              },
            )
            await onSuccess?.(finalResult)
          } else {
            notify.success("Draft saved", {
              description: "No changes needed.",
            })
          }
        } finally {
          bypassBlockerRef.current = false
        }
      } catch (error) {
        bypassBlockerRef.current = false
        const parsed = parseApiError(error)
        const displayMessage =
          parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
          parsed.status === 429
            ? formatRateLimitMessage(parsed)
            : parsed.message

        if (detailsSavedThisAttempt) {
          setPartialSaveNote(
            "Details saved cleanly and version updated. Your question edits are preserved below—fix the issue and click Save draft to retry.",
          )
        }
        const isLockConflict =
          parsed.code === API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT
        setErrorTitle(isLockConflict ? "Edit conflict detected" : "Save failed")
        setShowReloadAction(isLockConflict)
        setSubmitError(displayMessage)
        notify.error("Unable to save draft", { description: displayMessage })
      }
    },
  })

  useEffect(() => {
    if (mode !== "edit" || !initialAssessment) {
      return
    }
    const nextSignature = `${initialAssessment.id}:${initialAssessment.lockVersion}`
    if (!forceReloadRef.current && internalSignatureRef.current === nextSignature) {
      return
    }
    forceReloadRef.current = false
    internalSignatureRef.current = nextSignature
    const nextBaseline = toBaseline(initialAssessment)
    persistedBaselineRef.current = nextBaseline
    setPersistedBaseline(nextBaseline)
    const nextQs = mapQuestionsFromDetail(initialAssessment)
    questionsRef.current = nextQs
    setQuestions(nextQs)
    form.reset(buildInitialValues("edit", initialAssessment))
    setShowQuestionValidation(false)
    setSubmitError(null)
    setPartialSaveNote(null)
    setShowReloadAction(false)
  }, [form, initialAssessment, mode])

  const computeHasUnsavedChanges = useCallback(
    (values: AssessmentFormValues, currentQuestions: readonly DraftAssessmentQuestionItem[]) => {
      const baseline = persistedBaselineRef.current
      if (!baseline) {
        return (
          values.title.trim().length > 0 ||
          values.description.trim().length > 0 ||
          values.instructionsMarkdown.trim().length > 0 ||
          values.durationMinutes !== 60 ||
          values.startsAt !== null ||
          values.endsAt !== null ||
          values.resultReleasePolicy !== "AFTER_WINDOW_ENDS" ||
          values.resultsReleaseAt !== null ||
          currentQuestions.length > 0
        )
      }
      const detailsChanged = !areDetailsEqual(
        normalizeDetails(values),
        baseline.details,
      )
      const questionsChanged = !areQuestionsEqual(
        normalizeQuestions(currentQuestions),
        baseline.questions,
      )
      return detailsChanged || questionsChanged
    },
    [],
  )

  const hasUnsavedWorkForBlocker = useCallback(() => {
    if (bypassBlockerRef.current) {
      return false
    }
    return computeHasUnsavedChanges(form.state.values, questionsRef.current)
  }, [computeHasUnsavedChanges, form])

  const blocker = useBlocker({
    shouldBlockFn: () => hasUnsavedWorkForBlocker(),
    enableBeforeUnload: () => hasUnsavedWorkForBlocker(),
    withResolver: true,
  })

  const executeReload = async () => {
    if (!onReloadLatest) {
      return
    }
    forceReloadRef.current = true
    await onReloadLatest()
  }

  const handleReloadClick = () => {
    const dirty = computeHasUnsavedChanges(form.state.values, questionsRef.current)
    if (dirty) {
      setConfirmReloadOpen(true)
      return
    }
    void executeReload()
  }

  const isSaving =
    createMutation.isPending ||
    updateMutation.isPending ||
    replaceQuestionsMutation.isPending
  const isPublishing = publishMutation.isPending
  const isBusy = isSaving || isPublishing

  const handleConfirmPublish = async () => {
    const target = persistedBaselineRef.current
    if (
      !target ||
      computeHasUnsavedChanges(form.state.values, questionsRef.current)
    ) {
      return
    }
    setSubmitError(null)
    setPartialSaveNote(null)
    setShowReloadAction(false)

    try {
      const published = await publishMutation.mutateAsync({
        assessmentId: target.id,
        input: { lockVersion: target.lockVersion },
      })
      internalSignatureRef.current = `${published.id}:${published.lockVersion}`
      const nextBaseline = toBaseline(published)
      persistedBaselineRef.current = nextBaseline
      setPersistedBaseline(nextBaseline)
      setConfirmPublishOpen(false)
      notify.success("Assessment published", {
        description:
          "Details, schedule, and question snapshots are now frozen.",
      })
      await onPublished?.(published)
    } catch (error) {
      setConfirmPublishOpen(false)
      const parsed = parseApiError(error)
      let displayMessage =
        parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED ||
        parsed.status === 429
          ? formatRateLimitMessage(parsed)
          : parsed.message

      if (parsed.code === API_ERROR_CODES.MCQ_NOT_PUBLISHED) {
        const nonPublishedRefs = questionsRef.current
          .map((q, index) => ({
            order: index + 1,
            status: q.sourceMcqStatus,
          }))
          .filter((item) => item.status !== "PUBLISHED")
        if (nonPublishedRefs.length > 0) {
          const labels = nonPublishedRefs
            .map((ref) => `Q${ref.order} (${ref.status})`)
            .join(", ")
          displayMessage = `${parsed.message} Non-published: ${labels}.`
        } else {
          displayMessage = `${parsed.message} One or more questions changed status concurrently—reload the assessment to inspect them.`
        }
      }

      const isConflict =
        parsed.code === API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT
      setErrorTitle(isConflict ? "Edit conflict detected" : "Publish failed")
      setShowReloadAction(
        isConflict || parsed.code === API_ERROR_CODES.MCQ_NOT_PUBLISHED,
      )
      setSubmitError(displayMessage)
      notify.error("Unable to publish", { description: displayMessage })
    }
  }

  const effectiveVersion = persistedBaseline?.lockVersion

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          {onCancel && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="gap-1.5 rounded-xl"
              onClick={onCancel}
            >
              <ArrowLeftIcon className="size-3.5" />
              Back to Assessments
            </Button>
          )}
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-2xl font-semibold tracking-tight">
                {mode === "edit" || persistedBaseline
                  ? "Edit Assessment Draft"
                  : "New Assessment"}
              </h1>
              <Badge variant="outline" className="text-xs">
                DRAFT
              </Badge>
              {typeof effectiveVersion === "number" && (
                <Badge variant="secondary" className="font-mono text-xs">
                  v{effectiveVersion}
                </Badge>
              )}
            </div>
          </div>
        </div>
      </div>

      {mode === "edit" && (initialAssessment?.activeInvitationCount ?? 0) > 0 && (
        <Alert className="rounded-2xl border-amber-500/45 bg-amber-500/8">
          <InfoIcon className="text-amber-600 dark:text-amber-400" />
          <AlertTitle>
            {initialAssessment?.activeInvitationCount} active{" "}
            {initialAssessment?.activeInvitationCount === 1
              ? "invitation"
              : "invitations"}{" "}
            retained in draft
          </AlertTitle>
          <AlertDescription>
            Hidden from candidates in draft. After republishing, remember to
            resend invitations from the assessment view.
          </AlertDescription>
        </Alert>
      )}

      {partialSaveNote && (
        <Alert className="rounded-2xl border-primary/40 bg-primary/5">
          <InfoIcon className="text-primary" />
          <AlertTitle>Details saved cleanly</AlertTitle>
          <AlertDescription>{partialSaveNote}</AlertDescription>
        </Alert>
      )}

      {submitError && (
        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>{errorTitle}</AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
            <span>{submitError}</span>
            {showReloadAction && onReloadLatest && (
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg bg-background text-foreground"
                onClick={handleReloadClick}
              >
                <RefreshCwIcon className="size-3" />
                Reload latest assessment
              </Button>
            )}
          </AlertDescription>
        </Alert>
      )}

      <form
        onSubmit={(event) => {
          event.preventDefault()
          event.stopPropagation()
          void form.handleSubmit()
        }}
        className="space-y-6"
      >
        <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
          <CardHeader>
            <CardTitle className="text-base">Details &amp; Instructions</CardTitle>
          </CardHeader>
          <CardContent className="space-y-5">
            <div className="grid gap-4 sm:grid-cols-[minmax(0,1fr)_180px]">
              <form.AppField
                name="title"
                children={(field) => (
                  <field.Input
                    label="Title"
                    required
                    placeholder="e.g. Campus Aptitude Screening"
                    maxLength={200}
                  />
                )}
              />

              <form.AppField
                name="durationMinutes"
                children={(field) => (
                  <field.Number
                    label="Duration (minutes)"
                    required
                    allowDecimal={false}
                    min={1}
                    step={1}
                  />
                )}
              />
            </div>

            <form.Field
              name="description"
              children={(field) => {
                const isInvalid =
                  field.state.meta.isTouched && !field.state.meta.isValid
                return (
                  <Field data-invalid={isInvalid}>
                    <FieldLabel htmlFor="assessment-description">
                      Description
                    </FieldLabel>
                    <Textarea
                      id="assessment-description"
                      name={field.name}
                      value={field.state.value}
                      onBlur={field.handleBlur}
                      onChange={(event) =>
                        field.handleChange(event.target.value)
                      }
                      aria-invalid={isInvalid}
                      placeholder="Short internal or candidate overview (optional)"
                      className="min-h-20"
                    />
                    <FieldError
                      errors={isInvalid ? field.state.meta.errors : undefined}
                    />
                  </Field>
                )
              }}
            />

            <form.AppField
              name="instructionsMarkdown"
              children={(field) => (
                <field.MarkdownEditor
                  label="Instructions Markdown"
                  toolbar="simple"
                  defaultMode="write"
                  previewVariant="default"
                  editorHeightClassName="h-[240px]"
                  description="Optional instructions shown to candidates before starting."
                />
              )}
            />
          </CardContent>
        </Card>

        <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
          <CardHeader>
            <CardTitle className="text-base">
              Schedule &amp; Result Release
            </CardTitle>
          </CardHeader>
          <CardContent className="space-y-6">
            <form.Subscribe
              selector={(state) => ({
                startsAt: state.values.startsAt,
                endsAt: state.values.endsAt,
                durationMinutes: state.values.durationMinutes,
                errors: state.fieldMeta.endsAt?.errors,
              })}
              children={({ startsAt, endsAt, durationMinutes, errors }) => {
                const firstError = errors?.[0]
                const errorMessage =
                  typeof firstError === "string"
                    ? firstError
                    : firstError &&
                        typeof firstError === "object" &&
                        "message" in firstError
                      ? String((firstError as { message?: unknown }).message)
                      : undefined
                return (
                  <AssessmentScheduleFields
                    startsAt={startsAt}
                    endsAt={endsAt}
                    durationMinutes={
                      Number.isFinite(durationMinutes) && durationMinutes >= 1
                        ? durationMinutes
                        : 1
                    }
                    timeZone={browserTimeZone}
                    errorMessage={errorMessage}
                    onChange={(next) => {
                      form.setFieldValue("startsAt", next.startsAt)
                      form.setFieldValue("endsAt", next.endsAt)
                    }}
                  />
                )
              }}
            />

            <form.Subscribe
              selector={(state) => state.values.resultReleasePolicy}
              children={(policy) => {
                return (
                  <div className="space-y-3 border-t border-border/60 pt-5">
                    <Field>
                      <FieldLabel>Result Release Policy</FieldLabel>
                      <RadioGroup
                        value={policy}
                        disabled={isBusy}
                        onValueChange={(nextValue) => {
                          const nextPolicy = nextValue as ResultReleasePolicy
                          form.setFieldValue("resultReleasePolicy", nextPolicy)
                          if (nextPolicy !== "SCHEDULED_AT") {
                            form.setFieldValue("resultsReleaseAt", null)
                          }
                        }}
                        className="grid gap-2.5 sm:grid-cols-3"
                      >
                        <label className="flex cursor-pointer items-start gap-2.5 rounded-xl border border-border/70 bg-background/60 p-3 text-sm has-data-checked:border-primary/60 has-data-checked:bg-primary/5">
                          <RadioGroupItem
                            value="AFTER_WINDOW_ENDS"
                            id="policy-after-closes"
                            className="mt-0.5"
                          />
                          <div className="space-y-0.5">
                            <span className="font-medium">
                              After Assessment Closes
                            </span>
                            <p className="text-xs text-muted-foreground">
                              Reveals once window ends.
                            </p>
                          </div>
                        </label>

                        <label className="flex cursor-pointer items-start gap-2.5 rounded-xl border border-border/70 bg-background/60 p-3 text-sm has-data-checked:border-primary/60 has-data-checked:bg-primary/5">
                          <RadioGroupItem
                            value="IMMEDIATELY_ON_SUBMIT"
                            id="policy-immediate"
                            className="mt-0.5"
                          />
                          <div className="space-y-0.5">
                            <span className="font-medium">
                              Immediately on Submit
                            </span>
                            <p className="text-xs text-muted-foreground">
                              Reveals right after submit.
                            </p>
                          </div>
                        </label>

                        <label className="flex cursor-pointer items-start gap-2.5 rounded-xl border border-border/70 bg-background/60 p-3 text-sm has-data-checked:border-primary/60 has-data-checked:bg-primary/5">
                          <RadioGroupItem
                            value="SCHEDULED_AT"
                            id="policy-scheduled"
                            className="mt-0.5"
                          />
                          <div className="space-y-0.5">
                            <span className="font-medium">
                              Custom Date &amp; Time
                            </span>
                            <p className="text-xs text-muted-foreground">
                              Reveals at a scheduled time.
                            </p>
                          </div>
                        </label>
                      </RadioGroup>
                    </Field>

                    {policy === "SCHEDULED_AT" && (
                      <form.Field
                        name="resultsReleaseAt"
                        children={(releaseField) => {
                          const firstReleaseError =
                            releaseField.state.meta.errors?.[0]
                          const releaseErrorMessage =
                            typeof firstReleaseError === "string"
                              ? firstReleaseError
                              : firstReleaseError &&
                                  typeof firstReleaseError === "object" &&
                                  "message" in firstReleaseError
                                ? String(
                                    (
                                      firstReleaseError as {
                                        message?: unknown
                                      }
                                    ).message,
                                  )
                                : undefined
                          return (
                            <div className="max-w-md space-y-2 pt-1">
                              <BoundDateTimePicker
                                id="assessment-results-release-at"
                                label="Result release time"
                                defaultTime="18:00"
                                value={releaseField.state.value}
                                timeZone={browserTimeZone}
                                disabled={isBusy}
                                onChange={(nextIso) =>
                                  releaseField.handleChange(nextIso)
                                }
                              />
                              {releaseErrorMessage && (
                                <FieldError
                                  errors={[{ message: releaseErrorMessage }]}
                                />
                              )}
                            </div>
                          )
                        }}
                      />
                    )}
                  </div>
                )
              }}
            />
          </CardContent>
        </Card>

        <AssessmentQuestionsEditor
          items={questions}
          showValidationErrors={showQuestionValidation}
          disabled={isBusy}
          onChange={setQuestions}
        />

        <form.Subscribe
          selector={(state) => state.values}
          children={(values) => {
            const hasUnsavedChanges = computeHasUnsavedChanges(
              values,
              questions,
            )
            return (
              <AssessmentPublishChecklist
                startsAt={values.startsAt}
                endsAt={values.endsAt}
                durationMinutes={
                  Number.isFinite(values.durationMinutes) &&
                  values.durationMinutes >= 1
                    ? values.durationMinutes
                    : 1
                }
                resultReleasePolicy={values.resultReleasePolicy}
                resultsReleaseAt={values.resultsReleaseAt}
                questions={questions}
                hasUnsavedChanges={hasUnsavedChanges}
                isDraftPersisted={persistedBaseline !== null}
                isBusy={isBusy}
                onRequestPublish={() => setConfirmPublishOpen(true)}
              />
            )
          }}
        />

        <div className="flex flex-wrap items-center justify-end gap-3 rounded-2xl border border-border/70 bg-card/85 px-5 py-4">
          {onCancel && (
            <Button
              type="button"
              variant="outline"
              disabled={isBusy}
              className="rounded-xl"
              onClick={onCancel}
            >
              Cancel
            </Button>
          )}
          <form.AppForm>
            <form.SubmitButton
              disabled={isBusy}
              loadingLabel="Saving draft..."
              className="rounded-xl"
            >
              Save draft
            </form.SubmitButton>
          </form.AppForm>
        </div>
      </form>

      <AlertDialog
        open={confirmPublishOpen}
        onOpenChange={(open) => {
          if (!open && !isPublishing) {
            setConfirmPublishOpen(false)
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogMedia className="bg-primary/10 text-primary">
              <SendIcon />
            </AlertDialogMedia>
            <AlertDialogTitle>Publish assessment?</AlertDialogTitle>
            <AlertDialogDescription>
              Publishing freezes the title, instructions, schedule, marks, and a
              snapshot of every question and image. Future MCQ edits will not
              change this assessment.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={isPublishing}>Cancel</AlertDialogCancel>
            <AlertDialogAction
              disabled={isPublishing}
              onClick={(event) => {
                event.preventDefault()
                void handleConfirmPublish()
              }}
            >
              {isPublishing ? (
                <>
                  <Spinner />
                  Publishing...
                </>
              ) : (
                "Confirm publish"
              )}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <AlertDialog open={blocker.status === "blocked"}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Discard unsaved changes?</AlertDialogTitle>
            <AlertDialogDescription>
              You have unsaved assessment edits or question changes. Leaving now
              will discard them.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel onClick={() => blocker.reset?.()}>
              Stay
            </AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              onClick={() => blocker.proceed?.()}
            >
              Discard changes
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <AlertDialog
        open={confirmReloadOpen}
        onOpenChange={(open) => setConfirmReloadOpen(open)}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>
              Discard unsaved edits and reload?
            </AlertDialogTitle>
            <AlertDialogDescription>
              Reloading the latest version from the server will discard your
              unsaved detail, schedule, and question changes.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>Keep editing</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              onClick={() => {
                setConfirmReloadOpen(false)
                void executeReload()
              }}
            >
              Discard edits &amp; reload
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}
