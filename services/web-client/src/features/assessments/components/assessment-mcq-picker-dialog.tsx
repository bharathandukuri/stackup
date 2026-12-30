import { useEffect, useMemo, useState } from "react"
import {
  AlertCircleIcon,
  CheckCircle2Icon,
  ChevronLeftIcon,
  ChevronRightIcon,
  PlusIcon,
  RefreshCwIcon,
  RotateCcwIcon,
  SearchIcon,
} from "lucide-react"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Checkbox } from "@/components/ui/checkbox"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { Skeleton } from "@/components/ui/skeleton"
import { useMcqsQuery } from "@/features/mcqs/hooks/use-mcqs-queries"
import type { McqDifficulty, McqSummary } from "@/features/mcqs/types/mcq"
import { useTopicsQuery } from "@/features/topics/hooks/use-topics-queries"
import { flattenTopicOptions } from "@/features/topics/utils/topic-tree"
import { parseApiError } from "@/lib/api-error"

export interface AssessmentMcqPickerDialogProps {
  open: boolean
  alreadyAddedMcqIds: ReadonlySet<string>
  onOpenChange: (open: boolean) => void
  onAddQuestions: (selected: McqSummary[]) => void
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

const ALL_VALUE = "__ALL__"

function PickerDialogBody({
  alreadyAddedMcqIds,
  onClose,
  onAddQuestions,
}: {
  alreadyAddedMcqIds: ReadonlySet<string>
  onClose: () => void
  onAddQuestions: (selected: McqSummary[]) => void
}) {
  const [page, setPage] = useState(0)
  const [searchInput, setSearchInput] = useState("")
  const [debouncedSearch, setDebouncedSearch] = useState("")
  const [topicId, setTopicId] = useState<string>("")
  const [difficulty, setDifficulty] = useState<McqDifficulty | "">("")
  const [selectedMap, setSelectedMap] = useState<Map<string, McqSummary>>(
    () => new Map(),
  )

  useEffect(() => {
    const trimmed = searchInput.trim()
    if (trimmed === debouncedSearch) {
      return
    }
    const timer = window.setTimeout(() => {
      setDebouncedSearch(trimmed)
      setPage(0)
    }, 300)
    return () => window.clearTimeout(timer)
  }, [debouncedSearch, searchInput])

  const topicsQuery = useTopicsQuery()
  const topicOptions = useMemo(
    () => flattenTopicOptions(topicsQuery.data?.roots ?? []),
    [topicsQuery.data?.roots],
  )
  const selectedTopicLabel =
    topicOptions.find((t) => t.id === topicId)?.label ?? "All topics"

  const mcqsQuery = useMcqsQuery({
    page,
    size: 10,
    search: debouncedSearch || undefined,
    topicId: topicId || undefined,
    difficulty: difficulty || undefined,
    status: "PUBLISHED",
    sortBy: "createdAt",
    sortDir: "desc",
  })

  const pageData = mcqsQuery.data
  const items = pageData?.items ?? []

  const hasFilters = Boolean(
    searchInput.trim() || topicId || difficulty,
  )

  const toggleItem = (item: McqSummary, nextChecked: boolean) => {
    if (alreadyAddedMcqIds.has(item.id)) {
      return
    }
    setSelectedMap((prev) => {
      const next = new Map(prev)
      if (nextChecked) {
        next.set(item.id, item)
      } else {
        next.delete(item.id)
      }
      return next
    })
  }

  const handleResetFilters = () => {
    setSearchInput("")
    setDebouncedSearch("")
    setTopicId("")
    setDifficulty("")
    setPage(0)
  }

  const handleConfirmAdd = () => {
    if (selectedMap.size === 0) {
      return
    }
    onAddQuestions(Array.from(selectedMap.values()))
    onClose()
  }

  return (
    <>
      <DialogHeader className="shrink-0 border-b border-border/70 px-6 py-4 pr-14">
        <div className="flex flex-wrap items-center gap-2">
          <DialogTitle>Pick Published MCQs</DialogTitle>
          <Badge variant="default" className="text-xs">
            Published only
          </Badge>
        </div>
        <DialogDescription>
          Filter and select published MCQs to add to this draft. Selections
          persist across pages and filters.
        </DialogDescription>
      </DialogHeader>

      <div className="shrink-0 border-b border-border/70 bg-muted/20 px-6 py-3">
        <div className="flex flex-wrap items-center gap-2.5">
          <div className="relative min-w-[220px] flex-1">
            <SearchIcon className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" />
            <Input
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
              placeholder="Search published MCQs..."
              aria-label="Search published MCQs"
              className="h-9 rounded-xl pl-9"
            />
          </div>

          <Select
            value={topicId || ALL_VALUE}
            onValueChange={(nextValue) => {
              setTopicId(!nextValue || nextValue === ALL_VALUE ? "" : nextValue)
              setPage(0)
            }}
          >
            <SelectTrigger
              aria-label="Filter by topic"
              className="h-9 w-52 rounded-xl"
            >
              <SelectValue>{selectedTopicLabel}</SelectValue>
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_VALUE}>All topics</SelectItem>
              {topicOptions.map((item) => (
                <SelectItem key={item.id} value={item.id}>
                  {item.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>

          <Select
            value={difficulty || ALL_VALUE}
            onValueChange={(nextValue) => {
              setDifficulty(
                !nextValue || nextValue === ALL_VALUE
                  ? ""
                  : (nextValue as McqDifficulty),
              )
              setPage(0)
            }}
          >
            <SelectTrigger
              aria-label="Filter by difficulty"
              className="h-9 w-40 rounded-xl"
            >
              <SelectValue>
                {difficulty ? difficulty : "All difficulties"}
              </SelectValue>
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL_VALUE}>All difficulties</SelectItem>
              <SelectItem value="EASY">EASY</SelectItem>
              <SelectItem value="MEDIUM">MEDIUM</SelectItem>
              <SelectItem value="HARD">HARD</SelectItem>
            </SelectContent>
          </Select>

          {hasFilters && (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              className="h-9 gap-1 rounded-xl text-muted-foreground"
              onClick={handleResetFilters}
            >
              <RotateCcwIcon className="size-3.5" />
              Reset
            </Button>
          )}
        </div>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto px-6 py-4">
        {mcqsQuery.isPending ? (
          <div className="space-y-3">
            {Array.from({ length: 4 }).map((_, idx) => (
              <Skeleton key={idx} className="h-16 w-full rounded-2xl" />
            ))}
          </div>
        ) : mcqsQuery.isError ? (
          <Alert variant="destructive" className="rounded-2xl">
            <AlertCircleIcon />
            <AlertDescription className="flex flex-wrap items-center justify-between gap-2">
              <span>{parseApiError(mcqsQuery.error).message}</span>
              <Button
                type="button"
                variant="outline"
                size="xs"
                className="gap-1 rounded-lg bg-background text-foreground"
                onClick={() => void mcqsQuery.refetch()}
              >
                <RefreshCwIcon className="size-3" />
                Retry
              </Button>
            </AlertDescription>
          </Alert>
        ) : items.length === 0 ? (
          <div className="rounded-2xl border border-dashed border-border/80 bg-muted/15 px-6 py-10 text-center">
            <p className="text-sm font-medium text-foreground">
              No published MCQs match these filters
            </p>
            <p className="mt-1 text-xs text-muted-foreground">
              Only published MCQs can be added to an assessment.
            </p>
          </div>
        ) : (
          <div className="space-y-2.5">
            {items.map((item) => {
              const alreadyAdded = alreadyAddedMcqIds.has(item.id)
              const checked = alreadyAdded || selectedMap.has(item.id)
              return (
                <label
                  key={item.id}
                  className="flex cursor-pointer items-start gap-3 rounded-2xl border border-border/75 bg-card/90 px-4 py-3 transition-colors hover:border-primary/40 has-[[data-disabled]]:cursor-not-allowed has-[[data-disabled]]:opacity-65"
                >
                  <Checkbox
                    checked={checked}
                    disabled={alreadyAdded}
                    onCheckedChange={(next) => toggleItem(item, Boolean(next))}
                    aria-label={`Select MCQ ${summarizePrompt(item.promptMarkdown)}`}
                    className="mt-0.5"
                  />
                  <div className="min-w-0 flex-1 space-y-1">
                    <p className="line-clamp-2 text-sm font-medium text-foreground">
                      {summarizePrompt(item.promptMarkdown)}
                    </p>
                    <div className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
                      <Badge variant="outline" className="text-[11px] font-normal">
                        {item.topicName}
                      </Badge>
                      <Badge variant="secondary" className="text-[11px]">
                        {item.difficulty}
                      </Badge>
                      <span>
                        {item.selectionMode === "MULTI"
                          ? "Multi-select"
                          : "Single choice"}
                      </span>
                      <span>·</span>
                      <span>{item.optionCount} options</span>
                      {alreadyAdded && (
                        <Badge
                          variant="outline"
                          className="gap-1 border-emerald-500/40 text-[11px] text-emerald-700 dark:text-emerald-400"
                        >
                          <CheckCircle2Icon className="size-3" />
                          Already added
                        </Badge>
                      )}
                    </div>
                  </div>
                </label>
              )
            })}
          </div>
        )}
      </div>

      <DialogFooter className="shrink-0 flex-col gap-3 border-t border-border/70 bg-muted/20 px-6 py-3.5 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
          {pageData && (
            <>
              <Button
                type="button"
                variant="outline"
                size="xs"
                disabled={!pageData.hasPrevious}
                className="gap-1 rounded-lg"
                onClick={() => setPage((p) => Math.max(0, p - 1))}
              >
                <ChevronLeftIcon className="size-3.5" />
                Prev
              </Button>
              <span className="tabular-nums">
                Page {pageData.page + 1} of {Math.max(pageData.totalPages, 1)}
              </span>
              <Button
                type="button"
                variant="outline"
                size="xs"
                disabled={!pageData.hasNext}
                className="gap-1 rounded-lg"
                onClick={() => setPage((p) => p + 1)}
              >
                Next
                <ChevronRightIcon className="size-3.5" />
              </Button>
            </>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {selectedMap.size > 0 && (
            <Button
              type="button"
              variant="ghost"
              size="sm"
              className="rounded-xl text-muted-foreground"
              onClick={() => setSelectedMap(new Map())}
            >
              Clear ({selectedMap.size})
            </Button>
          )}
          <Button
            type="button"
            variant="outline"
            size="sm"
            className="rounded-xl"
            onClick={onClose}
          >
            Cancel
          </Button>
          <Button
            type="button"
            size="sm"
            disabled={selectedMap.size === 0}
            className="gap-1.5 rounded-xl"
            onClick={handleConfirmAdd}
          >
            <PlusIcon className="size-4" />
            Add selected ({selectedMap.size})
          </Button>
        </div>
      </DialogFooter>
    </>
  )
}

export function AssessmentMcqPickerDialog({
  open,
  alreadyAddedMcqIds,
  onOpenChange,
  onAddQuestions,
}: AssessmentMcqPickerDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="flex max-h-[90vh] flex-col gap-0 overflow-hidden rounded-3xl p-0 sm:max-w-5xl">
        {open && (
          <PickerDialogBody
            alreadyAddedMcqIds={alreadyAddedMcqIds}
            onClose={() => onOpenChange(false)}
            onAddQuestions={onAddQuestions}
          />
        )}
      </DialogContent>
    </Dialog>
  )
}
