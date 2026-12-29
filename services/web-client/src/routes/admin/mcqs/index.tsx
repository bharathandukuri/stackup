import { useCallback, useMemo, useState } from "react"
import { createFileRoute, Link, useNavigate } from "@tanstack/react-router"
import { LayersIcon, PlusIcon } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { McqBankPanel } from "@/features/mcqs/components/mcq-bank-panel"
import {
  cleanMcqsSearchParams,
  type McqsSearchParams,
} from "@/features/mcqs/utils/mcq-search"
import { DeleteTopicDialog } from "@/features/topics/components/delete-topic-dialog"
import { TopicFormDialog } from "@/features/topics/components/topic-form-dialog"
import { TopicTreePanel } from "@/features/topics/components/topic-tree-panel"
import { useTopicsQuery } from "@/features/topics/hooks/use-topics-queries"
import type { TopicNode } from "@/features/topics/types/topic"
import { findTopicSelection } from "@/features/topics/utils/topic-tree"

export const Route = createFileRoute("/admin/mcqs/")({
  validateSearch: (search: Record<string, unknown>): McqsSearchParams =>
    cleanMcqsSearchParams(search),
  component: AdminMcqsPage,
})

interface TopicDialogState {
  open: boolean
  mode: "create" | "edit"
  topic: TopicNode | null
  initialParentId: string | null
}

const INITIAL_DIALOG_STATE: TopicDialogState = {
  open: false,
  mode: "create",
  topic: null,
  initialParentId: null,
}

function AdminMcqsPage() {
  const navigate = useNavigate({ from: "/admin/mcqs/" })
  const urlSearch = Route.useSearch()

  const [topicDialog, setTopicDialog] =
    useState<TopicDialogState>(INITIAL_DIALOG_STATE)
  const [deletingTopic, setDeletingTopic] = useState<TopicNode | null>(null)
  const [totalElements, setTotalElements] = useState<number | undefined>(
    undefined,
  )

  const topicsQuery = useTopicsQuery()
  const roots = useMemo(
    () => topicsQuery.data?.roots ?? [],
    [topicsQuery.data?.roots],
  )

  const selectedTopicId = urlSearch.topicId ?? null
  const selectedContext = useMemo(
    () => findTopicSelection(roots, selectedTopicId),
    [roots, selectedTopicId],
  )

  const applySearchPatch = useCallback(
    (patch: Partial<McqsSearchParams>, replace = false) => {
      void navigate({
        search: (prev) => cleanMcqsSearchParams({ ...prev, ...patch }),
        replace,
      })
    },
    [navigate],
  )

  const handleDeletedTopic = (deletedId: string) => {
    if (
      selectedTopicId === deletedId ||
      selectedContext?.parent?.id === deletedId
    ) {
      applySearchPatch({ topicId: undefined, page: undefined }, true)
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div className="flex flex-col gap-1">
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-2xl font-semibold tracking-tight">MCQs</h1>
            <Badge variant="outline" className="text-xs font-medium">
              {roots.length} {roots.length === 1 ? "subject" : "subjects"}
            </Badge>
            {typeof totalElements === "number" && (
              <Badge
                variant="secondary"
                className="text-xs font-medium tabular-nums"
              >
                {totalElements} {totalElements === 1 ? "question" : "questions"}
              </Badge>
            )}
          </div>
          <p className="text-sm text-muted-foreground">
            Organize subjects and subtopics, filter questions, and manage
            assessments content.
          </p>
        </div>

        <Button
          size="sm"
          className="gap-1.5 rounded-xl"
          render={
            <Link
              to="/admin/mcqs/new"
              search={selectedTopicId ? { topicId: selectedTopicId } : {}}
            />
          }
        >
          <PlusIcon className="size-4" />
          New MCQ
        </Button>
      </div>

      <div className="grid grid-cols-1 items-start gap-6 lg:grid-cols-[300px_minmax(0,1fr)]">
        <TopicTreePanel
          selectedTopicId={selectedTopicId}
          onSelectTopic={(nextTopicId) =>
            applySearchPatch({
              topicId: nextTopicId ?? undefined,
              page: undefined,
            })
          }
          onCreateSubject={() =>
            setTopicDialog({
              open: true,
              mode: "create",
              topic: null,
              initialParentId: null,
            })
          }
          onAddSubtopic={(parent) =>
            setTopicDialog({
              open: true,
              mode: "create",
              topic: null,
              initialParentId: parent.id,
            })
          }
          onEditTopic={(topic) =>
            setTopicDialog({
              open: true,
              mode: "edit",
              topic,
              initialParentId: null,
            })
          }
          onDeleteTopic={(topic) => setDeletingTopic(topic)}
        />

        <div className="min-w-0 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-border/70 bg-card/85 px-4 py-3">
            <div className="space-y-0.5">
              <div className="flex flex-wrap items-center gap-2 text-sm font-medium">
                <LayersIcon className="size-4 text-primary" />
                {selectedContext?.parent && (
                  <span className="text-muted-foreground">
                    {selectedContext.parent.name} /
                  </span>
                )}
                <span>
                  {selectedContext ? selectedContext.topic.name : "All Topics"}
                </span>
                {selectedContext && (
                  <Badge variant="secondary" className="font-mono text-[11px]">
                    {selectedContext.topic.slug}
                  </Badge>
                )}
              </div>
              <p className="text-xs text-muted-foreground">
                {selectedContext?.topic.description ||
                  (selectedContext
                    ? selectedContext.parent
                      ? "Showing questions in this subtopic."
                      : `Includes questions in ${selectedContext.topic.name} and its ${selectedContext.topic.children.length} ${selectedContext.topic.children.length === 1 ? "subtopic" : "subtopics"}.`
                    : "Showing questions across all subjects and subtopics.")}
              </p>
            </div>
          </div>

          <McqBankPanel
            searchParams={urlSearch}
            onSearchPatch={applySearchPatch}
            roots={roots}
            onEditMcq={(mcqId) =>
              void navigate({
                to: "/admin/mcqs/$mcqId/edit",
                params: { mcqId },
              })
            }
            onTotalElementsChange={setTotalElements}
          />
        </div>
      </div>

      <TopicFormDialog
        open={topicDialog.open}
        mode={topicDialog.mode}
        topic={topicDialog.topic}
        initialParentId={topicDialog.initialParentId}
        rootSubjects={roots}
        onOpenChange={(open) =>
          setTopicDialog((prev) => ({
            ...prev,
            open,
            ...(open ? {} : { topic: null, initialParentId: null }),
          }))
        }
        onSaved={(saved) => {
          applySearchPatch({ topicId: saved.id, page: undefined })
        }}
      />

      <DeleteTopicDialog
        topic={deletingTopic}
        onOpenChange={(open) => {
          if (!open) {
            setDeletingTopic(null)
          }
        }}
        onDeleted={handleDeletedTopic}
      />
    </div>
  )
}
