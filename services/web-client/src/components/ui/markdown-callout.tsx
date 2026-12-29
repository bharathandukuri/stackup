import * as React from "react"
import {
  AlertTriangle,
  Flame,
  Info,
  Lightbulb,
  MessageSquareWarning,
} from "lucide-react"
import { cn } from "cn"
import type { AlertType } from "@/lib/markdown-plugins"

const ALERT_META: Record<
  AlertType,
  {
    label: string
    color: string
    icon: React.ComponentType<{ className?: string }>
  }
> = {
  NOTE: {
    label: "Note",
    color: "oklch(0.62 0.16 250)",
    icon: Info,
  },
  TIP: {
    label: "Tip",
    color: "oklch(0.62 0.17 150)",
    icon: Lightbulb,
  },
  IMPORTANT: {
    label: "Important",
    color: "oklch(0.62 0.18 295)",
    icon: MessageSquareWarning,
  },
  WARNING: {
    label: "Warning",
    color: "oklch(0.72 0.17 75)",
    icon: AlertTriangle,
  },
  CAUTION: {
    label: "Caution",
    color: "oklch(0.62 0.21 25)",
    icon: Flame,
  },
}

interface CalloutBlockProps extends React.HTMLAttributes<HTMLDivElement> {
  type: AlertType
}

/** Styled callout block for GitHub-style alert blockquotes. */
export function CalloutBlock({
  type,
  children,
  className,
  style,
  ...props
}: CalloutBlockProps) {
  const meta = ALERT_META[type] ?? ALERT_META.NOTE
  const Icon = meta.icon

  return (
    <div
      data-slot="markdown-callout"
      data-callout={type.toLowerCase()}
      className={cn(className)}
      style={
        {
          "--callout-color": meta.color,
          ...style,
        } as React.CSSProperties
      }
      {...props}
    >
      <div data-slot="markdown-callout-title">
        <Icon className="shrink-0" />
        <span>{meta.label}</span>
      </div>
      {children}
    </div>
  )
}
