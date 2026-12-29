import * as React from "react"
import { cn } from "cn"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogTitle,
} from "@/components/ui/dialog"

const ALT_WIDTH_RE = /^(.*?)\|(\d{2,4})$/

function parseImageAlt(rawAlt?: string): { alt: string; width?: number } {
  if (!rawAlt) return { alt: "" }
  const match = ALT_WIDTH_RE.exec(rawAlt.trim())
  if (!match) return { alt: rawAlt }
  const width = Number(match[2])
  if (!Number.isFinite(width) || width <= 0) return { alt: rawAlt }
  return { alt: match[1].trim(), width }
}

/**
 * Markdown image renderer supporting `alt|widthPx` width hints and a
 * click-to-zoom lightbox dialog. Preserves stripped `src` values (`undefined`)
 * so sanitizer-blocked URLs never emit a network request.
 */
export function ImageRenderer({
  src,
  alt,
  className,
  style,
  ...props
}: React.ImgHTMLAttributes<HTMLImageElement>) {
  const [open, setOpen] = React.useState(false)
  const { alt: cleanAlt, width } = parseImageAlt(alt)

  if (!src || src.length === 0) {
    return (
      <img
        alt={cleanAlt}
        className={className}
        style={style}
        {...props}
      />
    )
  }

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        aria-label={cleanAlt ? `Zoom image: ${cleanAlt}` : "Zoom image"}
        className="my-2 inline-block max-w-full cursor-zoom-in rounded-md border-0 bg-transparent p-0 text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
      >
        <img
          src={src}
          alt={cleanAlt}
          loading="lazy"
          style={{
            ...(width ? { width: `${width}px`, maxWidth: "100%" } : null),
            ...style,
          }}
          className={cn("h-auto max-w-full rounded-md", className)}
          {...props}
        />
      </button>

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="max-h-[92vh] overflow-auto sm:max-w-[min(94vw,1100px)]">
          <DialogTitle className="text-sm">
            {cleanAlt || "Image preview"}
          </DialogTitle>
          <DialogDescription className="sr-only">
            Full-size preview of {cleanAlt || "image"}
          </DialogDescription>
          <div className="flex w-full justify-center overflow-auto py-2">
            <img
              src={src}
              alt={cleanAlt}
              className="max-h-[78vh] w-auto max-w-full rounded-md object-contain"
            />
          </div>
        </DialogContent>
      </Dialog>
    </>
  )
}
