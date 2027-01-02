import { CheckIcon } from "lucide-react"
import { cn } from "@/lib/utils"

export interface QuestionPaletteItem {
  id: string
  number: number
  answered: boolean
  marks?: number
}

export type QuestionPaletteLayout = "grid" | "list"
export type QuestionPaletteColumns = 3 | 4 | 5

export interface QuestionPaletteSidebarProps {
  items: QuestionPaletteItem[]
  currentIndex: number
  onSelectQuestion: (questionNumber: number) => void
  layout?: QuestionPaletteLayout
  columns?: QuestionPaletteColumns
  showStats?: boolean
  className?: string
}

function getPaletteButtonStatusClass(isCurrent: boolean, answered: boolean) {
  if (isCurrent) {
    return "border-primary bg-primary text-primary-foreground shadow-xs"
  }
  if (answered) {
    return "border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300"
  }
  return "border-border/70 bg-background hover:bg-muted/60"
}

const GRID_COLUMN_CLASSES: Record<QuestionPaletteColumns, string> = {
  3: "grid-cols-3",
  4: "grid-cols-4",
  5: "grid-cols-5",
}

/**
 * Configurable question navigation sidebar used in the attempt workspace.
 * Supports switching between a numbered grid and a vertical list via props.
 */
export function QuestionPaletteSidebar({
  items,
  currentIndex,
  onSelectQuestion,
  layout = "grid",
  columns = 4,
  showStats = true,
  className,
}: QuestionPaletteSidebarProps) {
  const totalCount = items.length
  const answeredCount = items.filter((item) => item.answered).length
  const remainingCount = Math.max(0, totalCount - answeredCount)

  return (
    <div className={cn("flex h-full flex-col", className)}>
      <div className="border-b border-border/70 px-4 py-3.5">
        <div className="flex items-center justify-between gap-2">
          <h2 className="text-xs font-semibold tracking-wide text-muted-foreground uppercase">
            Questions
          </h2>
          <span className="text-xs font-semibold text-foreground tabular-nums">
            {answeredCount}/{totalCount}
          </span>
        </div>

        {showStats && (
          <div className="mt-2.5 space-y-2">
            <div className="h-1.5 w-full overflow-hidden rounded-full bg-muted">
              <div
                className="h-full rounded-full bg-primary transition-[width]"
                style={{
                  width:
                    totalCount > 0
                      ? `${Math.round((answeredCount / totalCount) * 100)}%`
                      : "0%",
                }}
              />
            </div>
            <div className="flex items-center justify-between text-[11px] text-muted-foreground tabular-nums">
              <span>{answeredCount} answered</span>
              <span>{remainingCount} remaining</span>
            </div>
          </div>
        )}
      </div>

      <div className="flex-1 overflow-y-auto p-4">
        <div
          className={cn(
            layout === "grid"
              ? cn("grid gap-2", GRID_COLUMN_CLASSES[columns])
              : "flex flex-col gap-1.5",
          )}
        >
          {items.map((item, idx) => {
            const isCurrent = idx === currentIndex
            const stateLabel = isCurrent
              ? "Current"
              : item.answered
                ? "Answered"
                : "Unanswered"

            return (
              <button
                key={item.id}
                type="button"
                onClick={() => onSelectQuestion(item.number)}
                aria-current={isCurrent ? "step" : undefined}
                aria-label={`Question ${item.number}, ${stateLabel}`}
                className={cn(
                  "transition-colors",
                  layout === "list"
                    ? "flex w-full items-center justify-between gap-2 rounded-xl border px-3 py-2 text-left text-xs font-medium"
                    : "relative flex h-9 items-center justify-center rounded-xl border text-xs font-semibold tabular-nums",
                  getPaletteButtonStatusClass(isCurrent, item.answered),
                )}
              >
                {layout === "list" ? (
                  <>
                    <span className="flex items-center gap-2 tabular-nums">
                      <span
                        className={cn(
                          "inline-block size-2 rounded-full",
                          isCurrent
                            ? "bg-primary-foreground"
                            : item.answered
                              ? "bg-emerald-500"
                              : "bg-muted-foreground/40",
                        )}
                      />
                      Question {item.number}
                    </span>
                    {item.marks !== undefined && (
                      <span
                        className={cn(
                          "text-[11px] tabular-nums",
                          isCurrent
                            ? "text-primary-foreground/85"
                            : "text-muted-foreground",
                        )}
                      >
                        +{item.marks}
                      </span>
                    )}
                  </>
                ) : (
                  <>
                    {item.number}
                    {item.answered && !isCurrent && (
                      <CheckIcon className="absolute top-1 right-1 size-2.5 opacity-80" />
                    )}
                  </>
                )}
              </button>
            )
          })}
        </div>
      </div>

      {showStats && (
        <div className="border-t border-border/70 px-4 py-3 text-[11px] text-muted-foreground">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5">
            <span className="inline-flex items-center gap-1.5">
              <span className="size-2.5 rounded-sm bg-primary" />
              Current
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="size-2.5 rounded-sm border border-emerald-500/50 bg-emerald-500/20" />
              Answered
            </span>
            <span className="inline-flex items-center gap-1.5">
              <span className="size-2.5 rounded-sm border border-border bg-background" />
              Unanswered
            </span>
          </div>
        </div>
      )}
    </div>
  )
}
