import * as React from "react"
import { cn } from "cn"
import { Skeleton } from "@/components/ui/skeleton"
import type {
  CodeEditorHandle,
  CodeEditorProps,
} from "./code-editor-types"

export type { CodeEditorHandle, CodeEditorProps }

const LazyCodeEditorCore = React.lazy(() => import("./code-editor-core"))

/**
 * Lazy-loaded CodeMirror 6 wrapper keeping `@codemirror/*` out of the main bundle.
 *
 * Differences from a native `<textarea>`:
 * - `onChange` receives `(value: string)` instead of a `ChangeEvent`.
 * - `ref` exposes `{ focus, getView }` (`CodeEditorHandle`) instead of `HTMLTextAreaElement`.
 * - `id`, `aria-invalid`, `aria-describedby`, `aria-labelledby`, and `aria-label` are
 *   forwarded to CodeMirror's focusable `.cm-content` `role="textbox"` element.
 */
export function CodeEditor(props: CodeEditorProps) {
  return (
    <React.Suspense
      fallback={
        <div
          data-slot="code-editor-fallback"
          aria-busy="true"
          className={cn(
            "flex items-center justify-center rounded-xl border border-input bg-muted/20 p-3",
            props.heightClassName ?? "min-h-[160px]",
            props.className,
          )}
        >
          <Skeleton className="h-full min-h-[120px] w-full rounded-lg" />
        </div>
      }
    >
      <LazyCodeEditorCore {...props} />
    </React.Suspense>
  )
}
