import { useEffect, useState } from "react"
import { AlertCircleIcon } from "lucide-react"
import { useAppForm } from "@/components/form"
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
import {
  Field,
  FieldDescription,
  FieldError,
  FieldGroup,
  FieldLabel,
} from "@/components/ui/field"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Textarea } from "@/components/ui/textarea"
import {
  useCreateTopicMutation,
  useUpdateTopicMutation,
} from "@/features/topics/hooks/use-topics-queries"
import {
  topicFormSchema,
  type TopicFormValues,
} from "@/features/topics/schemas/topic-schemas"
import type { TopicNode } from "@/features/topics/types/topic"
import {
  API_ERROR_CODES,
  formatRateLimitMessage,
  parseApiError,
} from "@/lib/api-error"
import { notify } from "@/lib/notify"

const ROOT_PARENT_VALUE = "__root__"

function buildSlugPreview(name: string): string {
  return name
    .normalize("NFKD")
    .replace(/\p{M}+/gu, "")
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 120)
}

export interface TopicFormDialogProps {
  open: boolean
  mode: "create" | "edit"
  topic?: TopicNode | null
  initialParentId?: string | null
  rootSubjects: TopicNode[]
  onOpenChange: (open: boolean) => void
  onSaved?: (saved: TopicNode) => void
}

export function TopicFormDialog({
  open,
  mode,
  topic,
  initialParentId = null,
  rootSubjects,
  onOpenChange,
  onSaved,
}: TopicFormDialogProps) {
  const createTopicMutation = useCreateTopicMutation()
  const updateTopicMutation = useUpdateTopicMutation()
  const dialogKey = `${mode}:${topic?.id ?? "new"}:${initialParentId ?? "root"}`
  const [submitErrorState, setSubmitErrorState] = useState<{
    key: string
    message: string
  } | null>(null)
  const submitError =
    submitErrorState?.key === dialogKey ? submitErrorState.message : null
  const setSubmitError = (message: string | null) => {
    setSubmitErrorState(message ? { key: dialogKey, message } : null)
  }

  const defaultValues: TopicFormValues =
    mode === "edit" && topic
      ? {
          name: topic.name,
          slug: topic.slug,
          description: topic.description ?? "",
          parentId: topic.parentId ?? ROOT_PARENT_VALUE,
          displayOrder: topic.displayOrder,
        }
      : {
          name: "",
          slug: "",
          description: "",
          parentId: initialParentId ?? ROOT_PARENT_VALUE,
          displayOrder: 0,
        }

  const form = useAppForm({
    defaultValues,
    validators: {
      onBlur: topicFormSchema,
      onChange: topicFormSchema,
      onSubmit: topicFormSchema,
    },
    onSubmit: async ({ value }) => {
      setSubmitError(null)
      const resolvedParentId =
        value.parentId === ROOT_PARENT_VALUE || !value.parentId
          ? null
          : value.parentId

      try {
        let saved: TopicNode
        if (mode === "edit" && topic) {
          saved = await updateTopicMutation.mutateAsync({
            topicId: topic.id,
            input: {
              name: value.name.trim(),
              slug: value.slug.trim() || undefined,
              description: value.description.trim() || undefined,
              parentId: resolvedParentId,
              displayOrder: value.displayOrder,
              lockVersion: topic.lockVersion,
            },
          })
          notify.success("Topic updated", {
            description: `${saved.name} changes saved.`,
          })
        } else {
          saved = await createTopicMutation.mutateAsync({
            name: value.name.trim(),
            slug: value.slug.trim() || undefined,
            description: value.description.trim() || undefined,
            parentId: resolvedParentId,
            displayOrder: value.displayOrder,
          })
          notify.success("Topic created", {
            description: `${saved.name} added to the topic tree.`,
          })
        }

        onOpenChange(false)
        onSaved?.(saved)
      } catch (error) {
        const parsed = parseApiError(error)
        if (parsed.code === API_ERROR_CODES.RATE_LIMIT_EXCEEDED) {
          const message = formatRateLimitMessage(parsed)
          setSubmitError(message)
          notify.error("Slow down", { description: message })
          return
        }
        setSubmitError(parsed.message)
      }
    },
  })

  useEffect(() => {
    if (!open) {
      return
    }
    form.reset(
      mode === "edit" && topic
        ? {
            name: topic.name,
            slug: topic.slug,
            description: topic.description ?? "",
            parentId: topic.parentId ?? ROOT_PARENT_VALUE,
            displayOrder: topic.displayOrder,
          }
        : {
            name: "",
            slug: "",
            description: "",
            parentId: initialParentId ?? ROOT_PARENT_VALUE,
            displayOrder: 0,
          },
    )
  }, [open, mode, topic, initialParentId, form])

  const hasSubtopics = mode === "edit" && (topic?.children.length ?? 0) > 0
  const selectableParents = rootSubjects.filter(
    (subject) => subject.id !== topic?.id,
  )

  return (
    <Dialog
      open={open}
      onOpenChange={(nextOpen) => {
        if (!nextOpen) {
          setSubmitError(null)
        }
        onOpenChange(nextOpen)
      }}
    >
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>
            {mode === "edit" ? "Edit topic" : "Create topic"}
          </DialogTitle>
          <DialogDescription>
            Organize MCQs into top-level subjects and subtopics.
          </DialogDescription>
        </DialogHeader>

        {submitError && (
          <Alert variant="destructive" className="rounded-xl">
            <AlertCircleIcon />
            <AlertDescription>{submitError}</AlertDescription>
          </Alert>
        )}

        <form
          onSubmit={(event) => {
            event.preventDefault()
            event.stopPropagation()
            void form.handleSubmit()
          }}
          className="space-y-4"
        >
          <FieldGroup className="gap-4">
            <form.AppField
              name="name"
              children={(field) => (
                <field.Input
                  label="Name"
                  required
                  placeholder="e.g. Number System"
                  autoComplete="off"
                />
              )}
            />

            <form.Subscribe
              selector={(state) => state.values.name}
              children={(currentName) => {
                const preview = buildSlugPreview(currentName)
                return (
                  <form.AppField
                    name="slug"
                    children={(field) => (
                      <field.Input
                        label="Slug"
                        placeholder={
                          preview ? `Auto: ${preview}` : "e.g. number-system"
                        }
                        description="Optional lowercase URL slug. Leave blank to auto-generate."
                        autoComplete="off"
                      />
                    )}
                  />
                )
              }}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              <form.Field
                name="parentId"
                children={(field) => {
                  const selectedOption = selectableParents.find(
                    (item) => item.id === field.state.value,
                  )
                  return (
                    <Field>
                      <FieldLabel htmlFor="topic-parent-select">
                        Parent subject
                      </FieldLabel>
                      <Select
                        value={field.state.value}
                        disabled={hasSubtopics}
                        onValueChange={(nextValue) =>
                          field.handleChange(nextValue ?? ROOT_PARENT_VALUE)
                        }
                      >
                        <SelectTrigger
                          id="topic-parent-select"
                          className="w-full"
                        >
                          <SelectValue>
                            {selectedOption
                              ? selectedOption.name
                              : "Top-level subject"}
                          </SelectValue>
                        </SelectTrigger>
                        <SelectContent>
                          <SelectItem value={ROOT_PARENT_VALUE}>
                            Top-level subject
                          </SelectItem>
                          {selectableParents.map((subject) => (
                            <SelectItem key={subject.id} value={subject.id}>
                              {subject.name}
                            </SelectItem>
                          ))}
                        </SelectContent>
                      </Select>
                      {hasSubtopics && (
                        <FieldDescription>
                          Cannot move under another subject while it has
                          subtopics.
                        </FieldDescription>
                      )}
                    </Field>
                  )
                }}
              />

              <form.AppField
                name="displayOrder"
                children={(field) => (
                  <field.Number label="Display order" min={0} step={1} />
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
                    <FieldLabel htmlFor="topic-description-input">
                      Description
                    </FieldLabel>
                    <Textarea
                      id="topic-description-input"
                      rows={3}
                      value={field.state.value}
                      onBlur={field.handleBlur}
                      onChange={(event) => field.handleChange(event.target.value)}
                      placeholder="Optional summary of concepts covered..."
                      aria-invalid={isInvalid}
                    />
                    <FieldError
                      errors={
                        isInvalid ? field.state.meta.errors : undefined
                      }
                    />
                  </Field>
                )
              }}
            />
          </FieldGroup>

          <DialogFooter className="pt-2">
            <Button
              type="button"
              variant="outline"
              onClick={() => onOpenChange(false)}
            >
              Cancel
            </Button>
            <form.AppForm>
              <form.SubmitButton
                loadingLabel={mode === "edit" ? "Saving..." : "Creating..."}
              >
                {mode === "edit" ? "Save changes" : "Create topic"}
              </form.SubmitButton>
            </form.AppForm>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
