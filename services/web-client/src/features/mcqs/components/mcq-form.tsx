import { useCallback, useEffect, useMemo, useRef, useState } from "react"
import { useBlocker } from "@tanstack/react-router"
import {
  AlertCircleIcon,
  ArrowLeftIcon,
  CheckIcon,
  ImageIcon,
  LockIcon,
  PlusIcon,
  RefreshCwIcon,
  Trash2Icon,
} from "lucide-react"
import { cn } from "cn"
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
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import {
  Field,
  FieldError,
  FieldLabel,
} from "@/components/ui/field"
import { type MarkdownImageStageSource } from "@/components/ui/markdown-editor"
import { PhotoEditorDialog } from "@/components/ui/photo-editor-dialog"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import {
  calculateMcqMultipartBytes,
  MAX_MCQ_REQUEST_BYTES,
  McqUploadLimitError,
} from "@/features/mcqs/api/mcqs-api"
import {
  useCreateMcqMutation,
  useUpdateMcqMutation,
} from "@/features/mcqs/hooks/use-mcqs-queries"
import {
  useStagedMcqMedia,
  validateMcqImageFile,
} from "@/features/mcqs/hooks/use-staged-mcq-media"
import {
  mcqFormSchema,
  type McqFormValues,
} from "@/features/mcqs/schemas/mcq-schemas"
import type {
  McqDetail,
  McqDifficulty,
  McqSelectionMode,
  McqStatus,
} from "@/features/mcqs/types/mcq"
import type { TopicNode } from "@/features/topics/types/topic"
import { flattenTopicOptions } from "@/features/topics/utils/topic-tree"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const OPTION_LETTERS = ["A", "B", "C", "D", "E", "F"] as const

const DIFFICULTY_LABELS: Record<McqDifficulty, string> = {
  EASY: "Easy",
  MEDIUM: "Medium",
  HARD: "Hard",
}

const SELECTION_MODE_LABELS: Record<McqSelectionMode, string> = {
  SINGLE: "Single choice",
  MULTI: "Multiple select",
}

const STATUS_LABELS: Record<McqStatus, string> = {
  DRAFT: "Draft",
  PUBLISHED: "Published",
  ARCHIVED: "Archived",
}

function formatMegabytes(bytes: number): string {
  return (bytes / (1024 * 1024)).toFixed(2)
}

function buildInitialValues(
  mode: "create" | "edit",
  initialMcq?: McqDetail | null,
  initialTopicId?: string,
): McqFormValues {
  if (mode === "edit" && initialMcq) {
    const sortedOptions = [...initialMcq.options].sort(
      (a, b) => a.optionOrder - b.optionOrder,
    )
    return {
      topicId: initialMcq.topicId,
      promptMarkdown: initialMcq.promptMarkdown,
      explanationMarkdown: initialMcq.explanationMarkdown ?? "",
      difficulty: initialMcq.difficulty,
      selectionMode: initialMcq.selectionMode,
      status: initialMcq.status,
      options:
        sortedOptions.length >= 2
          ? sortedOptions.map((opt) => ({
              labelMarkdown: opt.labelMarkdown,
              correct: opt.correct,
            }))
          : [
              { labelMarkdown: "", correct: false },
              { labelMarkdown: "", correct: false },
            ],
    }
  }

  return {
    topicId: initialTopicId ?? "",
    promptMarkdown: "",
    explanationMarkdown: "",
    difficulty: "MEDIUM",
    selectionMode: "SINGLE",
    status: "DRAFT",
    options: [
      { labelMarkdown: "", correct: false },
      { labelMarkdown: "", correct: false },
      { labelMarkdown: "", correct: false },
      { labelMarkdown: "", correct: false },
    ],
  }
}

export interface McqFormProps {
  mode: "create" | "edit"
  initialMcq?: McqDetail | null
  initialTopicId?: string
  roots: TopicNode[]
  onReloadLatest?: () => Promise<void> | void
  onSuccess?: (saved: McqDetail) => Promise<void> | void
  onCancel?: () => void
}

export function McqForm({
  mode,
  initialMcq,
  initialTopicId,
  roots,
  onReloadLatest,
  onSuccess,
  onCancel,
}: McqFormProps) {
  const createMutation = useCreateMcqMutation()
  const updateMutation = useUpdateMcqMutation()
  const media = useStagedMcqMedia()

  const [submitError, setSubmitError] = useState<string | null>(null)
  const [isConflictError, setIsConflictError] = useState(false)
  const [uploadAlert, setUploadAlert] = useState<string | null>(null)

  const [editorTarget, setEditorTarget] = useState<{
    file: File
    sessionKey: number
  } | null>(null)
  const editorSessionCounterRef = useRef(0)
  const pendingEditorResolverRef = useRef<((snippets: string[]) => void) | null>(
    null,
  )

  const bypassBlockerRef = useRef(false)

  const isLocked = Boolean(
    mode === "edit" && initialMcq?.usedInPublishedAssessment,
  )

  const topicOptions = useMemo(() => flattenTopicOptions(roots), [roots])
  const validInitialTopicId = useMemo(() => {
    if (mode === "edit") {
      return initialMcq?.topicId ?? ""
    }
    if (!initialTopicId) {
      return ""
    }
    return topicOptions.some((item) => item.id === initialTopicId)
      ? initialTopicId
      : ""
  }, [initialMcq?.topicId, initialTopicId, mode, topicOptions])

  const defaultValues = useMemo(
    () => buildInitialValues(mode, initialMcq, validInitialTopicId),
    [initialMcq, mode, validInitialTopicId],
  )

  const form = useAppForm({
    defaultValues,
    validators: {
      onSubmit: mcqFormSchema,
    },
    onSubmit: async ({ value }) => {
      if (isLocked) {
        return
      }
      setSubmitError(null)
      setIsConflictError(false)
      setUploadAlert(null)

      const explanationValue = value.explanationMarkdown.trim()
        ? value.explanationMarkdown
        : null
      const markdownFields = [
        value.promptMarkdown,
        explanationValue ?? "",
        ...value.options.map((opt) => opt.labelMarkdown),
      ]
      const activeParts = media.getActiveStagedParts(markdownFields)

      const payloadDraft = {
        topicId: value.topicId,
        promptMarkdown: value.promptMarkdown,
        explanationMarkdown: explanationValue,
        options: value.options,
        difficulty: value.difficulty,
        selectionMode: value.selectionMode,
        status: value.status,
      }

      const estimatedBytes = calculateMcqMultipartBytes(
        payloadDraft,
        activeParts,
      )
      if (estimatedBytes > MAX_MCQ_REQUEST_BYTES) {
        const message = `Total request size (${formatMegabytes(estimatedBytes)} MB) exceeds the 24 MB safe upload limit. Remove or compress an image before saving.`
        setSubmitError(message)
        notify.error("Upload size exceeded", { description: message })
        return
      }

      try {
        let saved: McqDetail
        if (mode === "edit" && initialMcq) {
          saved = await updateMutation.mutateAsync({
            mcqId: initialMcq.id,
            input: {
              ...payloadDraft,
              lockVersion: initialMcq.lockVersion,
              stagedImages: activeParts,
            },
          })
          notify.success("MCQ updated", {
            description: "Question changes and media have been saved.",
          })
        } else {
          saved = await createMutation.mutateAsync({
            ...payloadDraft,
            stagedImages: activeParts,
          })
          notify.success("MCQ created", {
            description: "The question has been added to the question bank.",
          })
        }

        bypassBlockerRef.current = true
        media.clearAll()
        await onSuccess?.(saved)
      } catch (error) {
        bypassBlockerRef.current = false
        if (error instanceof McqUploadLimitError) {
          setSubmitError(error.message)
          notify.error("Upload size exceeded", { description: error.message })
          return
        }

        const parsed = parseApiError(error)
        if (parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED) {
          const message = formatRateLimitMessage(parsed)
          setSubmitError(message)
          notify.error("Slow down", { description: message })
          return
        }
        setIsConflictError(
          parsed.code === API_ERROR_CODES.OPTIMISTIC_LOCK_CONFLICT,
        )
        setSubmitError(parsed.message)
        notify.error("Unable to save MCQ", { description: parsed.message })
      }
    },
  })

  // Keep form aligned when initialMcq loads/reloads asynchronously on Edit route.
  const syncedEditSignatureRef = useRef<string | null>(null)
  useEffect(() => {
    if (mode !== "edit" || !initialMcq) {
      return
    }
    const nextSignature = `${initialMcq.id}:${initialMcq.lockVersion}`
    if (syncedEditSignatureRef.current === nextSignature) {
      return
    }
    syncedEditSignatureRef.current = nextSignature
    form.reset(buildInitialValues("edit", initialMcq))
    setSubmitError(null)
    setIsConflictError(false)
  }, [form, initialMcq, mode])

  const hasUnsavedWork = useCallback(() => {
    if (bypassBlockerRef.current || isLocked) {
      return false
    }
    return form.state.isDirty || media.stagedCount > 0
  }, [form, isLocked, media.stagedCount])

  const blocker = useBlocker({
    shouldBlockFn: () => hasUnsavedWork(),
    enableBeforeUnload: () => hasUnsavedWork(),
    withResolver: true,
  })

  const handleStageImages = useCallback(
    async (
      files: File[],
      { source }: { source: MarkdownImageStageSource },
    ): Promise<string[]> => {
      if (isLocked) {
        return []
      }
      setUploadAlert(null)

      if (source === "picker" && files.length === 1) {
        const selected = files[0]
        try {
          // Validate type & per-file 5 MB cap up front without staging prematurely.
          validateMcqImageFile(selected)
        } catch (err) {
          const message =
            err instanceof Error ? err.message : "Could not stage image."
          setUploadAlert(message)
          notify.error("Invalid image", { description: message })
          return []
        }

        return new Promise<string[]>((resolve) => {
          if (pendingEditorResolverRef.current) {
            pendingEditorResolverRef.current([])
          }
          pendingEditorResolverRef.current = resolve
          editorSessionCounterRef.current += 1
          setEditorTarget({
            file: selected,
            sessionKey: editorSessionCounterRef.current,
          })
        })
      }

      const snippets: string[] = []
      for (const file of files) {
        try {
          const staged = media.stageFile(file)
          snippets.push(media.formatMarkdownSnippet(staged))
        } catch (err) {
          const message =
            err instanceof Error ? err.message : "Could not stage image."
          setUploadAlert(message)
          notify.error("Invalid image", { description: message })
        }
      }
      return snippets
    },
    [isLocked, media],
  )

  const handlePhotoEditorSave = (editedFile: File) => {
    try {
      const staged = media.stageFile(editedFile)
      const snippet = media.formatMarkdownSnippet(staged)
      pendingEditorResolverRef.current?.([snippet])
    } catch (err) {
      const message =
        err instanceof Error ? err.message : "Could not stage edited image."
      setUploadAlert(message)
      notify.error("Image staging failed", { description: message })
      pendingEditorResolverRef.current?.([])
    } finally {
      pendingEditorResolverRef.current = null
      setEditorTarget(null)
    }
  }

  const handlePhotoEditorOpenChange = (open: boolean) => {
    if (!open) {
      pendingEditorResolverRef.current?.([])
      pendingEditorResolverRef.current = null
      setEditorTarget(null)
    }
  }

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
              Back to MCQs
            </Button>
          )}
          <div>
            <h1 className="text-2xl font-semibold tracking-tight">
              {mode === "edit" ? "Edit MCQ" : "Create MCQ"}
            </h1>
            <p className="text-sm text-muted-foreground">
              {mode === "edit"
                ? "Update question content, options, and topic assignment."
                : "Author a Markdown & LaTeX question. Pasted or picked images stay local until you save."}
            </p>
          </div>
        </div>

        <form.Subscribe
          selector={(state) => state.values}
          children={(values) => {
            const metrics = media.getUploadMetrics(
              {
                topicId: values.topicId,
                promptMarkdown: values.promptMarkdown,
                explanationMarkdown: values.explanationMarkdown || null,
                options: values.options,
                difficulty: values.difficulty,
                selectionMode: values.selectionMode,
                status: values.status,
              },
              [
                values.promptMarkdown,
                values.explanationMarkdown,
                ...values.options.map((opt) => opt.labelMarkdown),
              ],
            )
            return (
              <Badge
                variant={metrics.exceedsLimit ? "destructive" : "secondary"}
                className="gap-1.5 rounded-xl px-3 py-1 font-mono text-xs tabular-nums"
              >
                <ImageIcon className="size-3.5" />
                {metrics.activeCount}{" "}
                {metrics.activeCount === 1 ? "staged image" : "staged images"} ·{" "}
                {formatMegabytes(metrics.totalBytes)} / 24.00 MB
              </Badge>
            )
          }}
        />
      </div>

      {isLocked && (
        <Alert className="rounded-2xl border-amber-500/40 bg-amber-500/10">
          <LockIcon className="text-amber-600 dark:text-amber-400" />
          <AlertTitle>Question locked</AlertTitle>
          <AlertDescription>
            This MCQ is used in a published assessment and can no longer be
            edited or deleted. You may still duplicate or archive it.
          </AlertDescription>
        </Alert>
      )}

      {submitError && (
        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertTitle>
            {isConflictError ? "Edit conflict detected" : "Save failed"}
          </AlertTitle>
          <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
            <span>{submitError}</span>
            {isConflictError && onReloadLatest && (
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg bg-background text-foreground"
                onClick={() => void onReloadLatest()}
              >
                <RefreshCwIcon className="size-3" />
                Reload latest question
              </Button>
            )}
          </AlertDescription>
        </Alert>
      )}

      {uploadAlert && (
        <Alert variant="destructive" className="rounded-2xl">
          <AlertCircleIcon />
          <AlertDescription>{uploadAlert}</AlertDescription>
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
            <CardTitle className="text-base">Question Settings</CardTitle>
            <CardDescription>
              Choose the topic, difficulty level, selection mode, and publication
              status.
            </CardDescription>
          </CardHeader>
          <CardContent className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <form.Field
              name="topicId"
              children={(field) => {
                const isInvalid =
                  (field.state.meta.isTouched || form.state.isSubmitted) &&
                  !field.state.meta.isValid
                const selectedTopic = topicOptions.find(
                  (item) => item.id === field.state.value,
                )
                return (
                  <Field data-invalid={isInvalid} className="sm:col-span-2 lg:col-span-1">
                    <FieldLabel htmlFor="mcq-topic-select">Topic *</FieldLabel>
                    <Select
                      value={field.state.value}
                      disabled={isLocked}
                      onValueChange={(nextValue) =>
                        field.handleChange(nextValue ?? "")
                      }
                    >
                      <SelectTrigger
                        id="mcq-topic-select"
                        aria-invalid={isInvalid}
                        className="w-full"
                      >
                        <SelectValue>
                          {selectedTopic
                            ? selectedTopic.label
                            : "Select a topic..."}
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
                    <FieldError
                      errors={
                        isInvalid ? field.state.meta.errors : undefined
                      }
                    />
                  </Field>
                )
              }}
            />

            <form.Field
              name="difficulty"
              children={(field) => (
                <Field>
                  <FieldLabel htmlFor="mcq-difficulty-select">
                    Difficulty
                  </FieldLabel>
                  <Select
                    value={field.state.value}
                    disabled={isLocked}
                    onValueChange={(nextValue) => {
                      if (nextValue) {
                        field.handleChange(nextValue as McqDifficulty)
                      }
                    }}
                  >
                    <SelectTrigger id="mcq-difficulty-select" className="w-full">
                      <SelectValue>
                        {DIFFICULTY_LABELS[field.state.value]}
                      </SelectValue>
                    </SelectTrigger>
                    <SelectContent>
                      {(Object.keys(DIFFICULTY_LABELS) as McqDifficulty[]).map(
                        (key) => (
                          <SelectItem key={key} value={key}>
                            {DIFFICULTY_LABELS[key]}
                          </SelectItem>
                        ),
                      )}
                    </SelectContent>
                  </Select>
                </Field>
              )}
            />

            <form.Field
              name="selectionMode"
              children={(field) => (
                <Field>
                  <FieldLabel htmlFor="mcq-selection-mode-select">
                    Answer Mode
                  </FieldLabel>
                  <Select
                    value={field.state.value}
                    disabled={isLocked}
                    onValueChange={(nextValue) => {
                      if (!nextValue) {
                        return
                      }
                      const nextMode = nextValue as McqSelectionMode
                      field.handleChange(nextMode)
                      if (nextMode === "SINGLE") {
                        const currentOpts = form.getFieldValue("options")
                        let foundCorrect = false
                        const normalized = currentOpts.map((opt) => {
                          if (opt.correct && !foundCorrect) {
                            foundCorrect = true
                            return opt
                          }
                          return opt.correct ? { ...opt, correct: false } : opt
                        })
                        form.setFieldValue("options", normalized)
                      }
                    }}
                  >
                    <SelectTrigger
                      id="mcq-selection-mode-select"
                      className="w-full"
                    >
                      <SelectValue>
                        {SELECTION_MODE_LABELS[field.state.value]}
                      </SelectValue>
                    </SelectTrigger>
                    <SelectContent>
                      {(
                        Object.keys(SELECTION_MODE_LABELS) as McqSelectionMode[]
                      ).map((key) => (
                        <SelectItem key={key} value={key}>
                          {SELECTION_MODE_LABELS[key]}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </Field>
              )}
            />

            <form.Field
              name="status"
              children={(field) => (
                <Field>
                  <FieldLabel htmlFor="mcq-status-select">Status</FieldLabel>
                  <Select
                    value={field.state.value}
                    disabled={isLocked}
                    onValueChange={(nextValue) => {
                      if (nextValue) {
                        field.handleChange(nextValue as McqStatus)
                      }
                    }}
                  >
                    <SelectTrigger id="mcq-status-select" className="w-full">
                      <SelectValue>
                        {STATUS_LABELS[field.state.value]}
                      </SelectValue>
                    </SelectTrigger>
                    <SelectContent>
                      {(Object.keys(STATUS_LABELS) as McqStatus[]).map((key) => (
                        <SelectItem key={key} value={key}>
                          {STATUS_LABELS[key]}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </Field>
              )}
            />
          </CardContent>
        </Card>

        <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
          <CardHeader>
            <CardTitle className="text-base">Question Prompt</CardTitle>
            <CardDescription>
              Supports GitHub-flavored Markdown, LaTeX equations, code blocks,
              and pasted or uploaded images.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <form.AppField
              name="promptMarkdown"
              children={(field) => (
                <field.MarkdownEditor
                  label="Prompt Markdown"
                  required
                  disabled={isLocked}
                  defaultMode="split"
                  previewVariant="default"
                  editorHeightClassName="h-[320px]"
                  placeholder="Write your question prompt in Markdown or LaTeX..."
                  resolveUploadUrl={media.resolveUploadUrl}
                  onStageImages={handleStageImages}
                />
              )}
            />
          </CardContent>
        </Card>

        <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
          <form.Field
            name="options"
            mode="array"
            children={(arrayField) => {
              const options = arrayField.state.value ?? []
              const arrayInvalid =
                (arrayField.state.meta.isTouched || form.state.isSubmitted) &&
                !arrayField.state.meta.isValid

              return (
                <>
                  <CardHeader className="flex flex-row flex-wrap items-center justify-between gap-2">
                    <div>
                      <CardTitle className="text-base">
                        Answer Options ({options.length}/6)
                      </CardTitle>
                      <CardDescription>
                        Provide 2 to 6 choices and mark the correct answer(s).
                      </CardDescription>
                    </div>
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      disabled={isLocked || options.length >= 6}
                      className="gap-1.5 rounded-xl"
                      onClick={() =>
                        arrayField.pushValue({
                          labelMarkdown: "",
                          correct: false,
                        })
                      }
                    >
                      <PlusIcon className="size-3.5" />
                      Add option
                    </Button>
                  </CardHeader>
                  <CardContent className="space-y-4">
                    {arrayInvalid && (
                      <FieldError errors={arrayField.state.meta.errors} />
                    )}

                    <form.Subscribe
                      selector={(state) => state.values.selectionMode}
                      children={(selectionMode) => (
                        <div className="space-y-4">
                          {options.map((_, index) => {
                            const letter =
                              OPTION_LETTERS[index] ?? String(index + 1)
                            return (
                              <div
                                key={index}
                                className="rounded-2xl border border-border/75 bg-background/50 p-4"
                              >
                                <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                                  <div className="flex items-center gap-2.5">
                                    <Badge
                                      variant="outline"
                                      className="font-mono text-xs"
                                    >
                                      Option {letter}
                                    </Badge>

                                    <form.Field
                                      name={`options[${index}].correct`}
                                      children={(correctField) => {
                                        const isCorrect = Boolean(
                                          correctField.state.value,
                                        )
                                        const handleToggle = () => {
                                          if (isLocked) {
                                            return
                                          }
                                          if (selectionMode === "SINGLE") {
                                            const current =
                                              form.getFieldValue("options")
                                            form.setFieldValue(
                                              "options",
                                              current.map((item, idx) => ({
                                                ...item,
                                                correct: idx === index,
                                              })),
                                            )
                                          } else {
                                            correctField.handleChange(
                                              !isCorrect,
                                            )
                                          }
                                        }

                                        return (
                                          <Button
                                            type="button"
                                            size="xs"
                                            variant={
                                              isCorrect ? "default" : "outline"
                                            }
                                            disabled={isLocked}
                                            aria-pressed={isCorrect}
                                            aria-label={`Mark Option ${letter} as correct`}
                                            className={cn(
                                              "gap-1.5 rounded-xl",
                                              isCorrect &&
                                                "bg-emerald-600 text-white hover:bg-emerald-600/90",
                                            )}
                                            onClick={handleToggle}
                                          >
                                            <CheckIcon className="size-3" />
                                            {isCorrect
                                              ? "Correct answer"
                                              : "Mark correct"}
                                          </Button>
                                        )
                                      }}
                                    />
                                  </div>

                                  <Button
                                    type="button"
                                    variant="ghost"
                                    size="xs"
                                    disabled={isLocked || options.length <= 2}
                                    aria-label={`Remove Option ${letter}`}
                                    className="gap-1 rounded-lg text-muted-foreground hover:text-destructive"
                                    onClick={() => arrayField.removeValue(index)}
                                  >
                                    <Trash2Icon className="size-3.5" />
                                    Remove
                                  </Button>
                                </div>

                                <form.AppField
                                  name={`options[${index}].labelMarkdown`}
                                  children={(optLabelField) => (
                                    <optLabelField.MarkdownEditor
                                      label={`Option ${letter} Markdown`}
                                      required
                                      disabled={isLocked}
                                      defaultMode="write"
                                      previewVariant="compact"
                                      editorHeightClassName="h-[150px]"
                                      placeholder={`Enter choice ${letter} content...`}
                                      resolveUploadUrl={media.resolveUploadUrl}
                                      onStageImages={handleStageImages}
                                    />
                                  )}
                                />
                              </div>
                            )
                          })}
                        </div>
                      )}
                    />
                  </CardContent>
                </>
              )
            }}
          />
        </Card>

        <Card className="rounded-2xl border-border/70 bg-card/85 shadow-none">
          <CardHeader>
            <CardTitle className="text-base">Explanation (Optional)</CardTitle>
            <CardDescription>
              Solution walkthrough shown when reviewing the answer.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <form.AppField
              name="explanationMarkdown"
              children={(field) => (
                <field.MarkdownEditor
                  label="Explanation Markdown"
                  disabled={isLocked}
                  defaultMode="write"
                  previewVariant="default"
                  editorHeightClassName="h-[220px]"
                  placeholder="Optional step-by-step explanation..."
                  resolveUploadUrl={media.resolveUploadUrl}
                  onStageImages={handleStageImages}
                />
              )}
            />
          </CardContent>
        </Card>

        <div className="flex flex-wrap items-center justify-end gap-3 border-t border-border/60 pt-4">
          {onCancel && (
            <Button
              type="button"
              variant="outline"
              className="rounded-xl"
              onClick={onCancel}
            >
              Cancel
            </Button>
          )}
          <form.AppForm>
            <form.SubmitButton
              disabled={isLocked}
              loadingLabel={mode === "edit" ? "Saving..." : "Creating..."}
              className="rounded-xl"
            >
              {mode === "edit" ? "Save changes" : "Create MCQ"}
            </form.SubmitButton>
          </form.AppForm>
        </div>
      </form>

      <PhotoEditorDialog
        open={editorTarget !== null}
        file={editorTarget?.file ?? null}
        sessionKey={editorTarget?.sessionKey ?? 0}
        title="Edit image before inserting"
        description="Adjust or annotate your image. It will stay local in browser memory until you save this MCQ."
        onOpenChange={handlePhotoEditorOpenChange}
        onSave={handlePhotoEditorSave}
      />

      <AlertDialog
        open={blocker.status === "blocked"}
        onOpenChange={(nextOpen) => {
          if (!nextOpen && blocker.status === "blocked") {
            blocker.reset()
          }
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Discard unsaved changes?</AlertDialogTitle>
            <AlertDialogDescription>
              You have unsaved edits or staged images in this question. Leaving
              now will discard them.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel
              onClick={() => {
                if (blocker.status === "blocked") {
                  blocker.reset()
                }
              }}
            >
              Stay on page
            </AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              onClick={() => {
                media.clearAll()
                if (blocker.status === "blocked") {
                  blocker.proceed()
                }
              }}
            >
              Discard &amp; leave
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  )
}
