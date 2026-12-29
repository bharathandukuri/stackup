import { useEffect, useRef, useState } from "react"
import {
  CheckIcon,
  DownloadIcon,
  FlipHorizontal2Icon,
  FlipVertical2Icon,
  PencilIcon,
  RotateCcwIcon,
  RotateCwIcon,
  SlidersHorizontalIcon,
  Undo2Icon,
  ZoomInIcon,
  ZoomOutIcon,
} from "lucide-react"
import { usePhotoEditor } from "react-photo-editor"
import { cn } from "cn"
import { Button } from "@/components/ui/button"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { Label } from "@/components/ui/label"
import { Slider } from "@/components/ui/slider"
import { Spinner } from "@/components/ui/spinner"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"

const BRUSH_PRESETS = [
  "#000000",
  "#ffffff",
  "#e11d48",
  "#f59e0b",
  "#10b981",
  "#3b82f6",
  "#8b5cf6",
] as const

const MAX_EDITOR_DIMENSION = 1400
const SLIDER_THROTTLE_MS = 48

async function prepareEditorFile(file: File): Promise<File> {
  if (typeof window === "undefined" || !file.type.startsWith("image/")) {
    return file
  }
  const objectUrl = URL.createObjectURL(file)
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const element = new Image()
      element.onload = () => resolve(element)
      element.onerror = () => reject(new Error("Failed to decode image"))
      element.src = objectUrl
    })

    const maxSide = Math.max(img.naturalWidth, img.naturalHeight)
    if (maxSide <= MAX_EDITOR_DIMENSION || maxSide === 0) {
      return file
    }

    const scale = MAX_EDITOR_DIMENSION / maxSide
    const targetWidth = Math.max(1, Math.round(img.naturalWidth * scale))
    const targetHeight = Math.max(1, Math.round(img.naturalHeight * scale))
    const canvas = document.createElement("canvas")
    canvas.width = targetWidth
    canvas.height = targetHeight
    const ctx = canvas.getContext("2d")
    if (!ctx) {
      return file
    }
    ctx.drawImage(img, 0, 0, targetWidth, targetHeight)

    const outputType =
      file.type === "image/jpeg" || file.type === "image/jpg"
        ? "image/jpeg"
        : "image/png"

    const blob = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, outputType, 0.92),
    )
    if (!blob) {
      return file
    }
    return new File([blob], file.name, {
      type: blob.type,
      lastModified: file.lastModified,
    })
  } catch {
    return file
  } finally {
    URL.revokeObjectURL(objectUrl)
  }
}

export interface PhotoEditorDialogProps {
  open: boolean
  file: File | null
  sessionKey?: number
  title?: string
  description?: string
  onOpenChange: (open: boolean) => void
  onSave: (editedFile: File) => void
}

export function PhotoEditorDialog({
  open,
  file,
  sessionKey = 0,
  title = "Edit image",
  description = "Adjust, rotate, flip, zoom, or annotate your image before saving.",
  onOpenChange,
  onSave,
}: PhotoEditorDialogProps) {
  const [preparedFile, setPreparedFile] = useState<{
    source: File
    sessionKey: number
    working: File
  } | null>(null)

  useEffect(() => {
    if (!open || !file) {
      return
    }
    let cancelled = false
    void prepareEditorFile(file).then((working) => {
      if (!cancelled) {
        setPreparedFile({ source: file, sessionKey, working })
      }
    })
    return () => {
      cancelled = true
    }
  }, [open, file, sessionKey])

  const activeWorkingFile =
    open &&
    file &&
    preparedFile?.source === file &&
    preparedFile.sessionKey === sessionKey
      ? preparedFile.working
      : null

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      {open && file && (
        <DialogContent
          overlayClassName="supports-backdrop-filter:backdrop-blur-none"
          className="flex max-h-[90vh] flex-col gap-0 overflow-hidden rounded-3xl p-0 sm:max-w-4xl"
        >
          {activeWorkingFile ? (
            <PhotoEditorDialogBody
              key={`${file.name}-${file.lastModified}-${sessionKey}`}
              file={activeWorkingFile}
              title={title}
              description={description}
              onClose={() => onOpenChange(false)}
              onSave={onSave}
            />
          ) : (
            <div className="flex h-80 items-center justify-center gap-2.5 text-sm text-muted-foreground">
              <Spinner />
              <span>Preparing image...</span>
            </div>
          )}
        </DialogContent>
      )}
    </Dialog>
  )
}

interface PhotoEditorDialogBodyProps {
  file: File
  title: string
  description: string
  onClose: () => void
  onSave: (editedFile: File) => void
}

function PhotoEditorDialogBody({
  file,
  title,
  description,
  onClose,
  onSave,
}: PhotoEditorDialogBodyProps) {
  const [isSaving, setIsSaving] = useState(false)
  const [activeTab, setActiveTab] = useState<"adjust" | "draw">("adjust")

  const {
    canvasRef,
    imageSrc,
    brightness,
    contrast,
    saturate,
    grayscale,
    rotate,
    flipHorizontal,
    flipVertical,
    zoom,
    isDragging,
    mode,
    lineColor,
    lineWidth,
    setBrightness,
    setContrast,
    setSaturate,
    setGrayscale,
    setRotate,
    setFlipHorizontal,
    setFlipVertical,
    setMode,
    setLineColor,
    setLineWidth,
    handleZoomIn,
    handleZoomOut,
    handlePointerDown,
    handlePointerUp,
    handlePointerMove,
    handleWheel,
    downloadImage,
    generateEditedFile,
    resetFilters,
    applyFilter,
  } = usePhotoEditor({ file })

  const applyFilterRef = useRef(applyFilter)
  useEffect(() => {
    applyFilterRef.current = applyFilter
  })

  // Force an initial canvas paint once imageSrc is ready and the Dialog portal
  // has mounted the canvas element (works around StrictMode + onload races).
  useEffect(() => {
    if (!imageSrc) {
      return
    }
    let cancelled = false
    let raf1 = 0
    let raf2 = 0
    const preload = new Image()
    preload.onload = () => {
      if (cancelled) {
        return
      }
      raf1 = requestAnimationFrame(() => {
        raf2 = requestAnimationFrame(() => {
          if (!cancelled) {
            applyFilterRef.current()
          }
        })
      })
    }
    preload.src = imageSrc
    return () => {
      cancelled = true
      cancelAnimationFrame(raf1)
      cancelAnimationFrame(raf2)
    }
  }, [imageSrc])

  const handleSave = async () => {
    setIsSaving(true)
    try {
      const editedFile = await generateEditedFile()
      if (editedFile) {
        onSave(editedFile)
        onClose()
      }
    } finally {
      setIsSaving(false)
    }
  }

  const handleReset = () => {
    resetFilters()
    setActiveTab("adjust")
  }

  const adjustRotateBy = (delta: number) => {
    setRotate((prev) => {
      const next = prev + delta
      if (next > 180) return next - 360
      if (next < -180) return next + 360
      return next
    })
  }

  return (
    <>
      <DialogHeader className="shrink-0 border-b border-border/70 px-6 py-4 pr-14">
        <DialogTitle>{title}</DialogTitle>
        <DialogDescription>{description}</DialogDescription>
      </DialogHeader>

      <div className="grid min-h-0 flex-1 overflow-y-auto lg:grid-cols-[1fr_19rem]">
        <div className="flex min-w-0 flex-col gap-3 p-5">
          <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-border/80 bg-muted/40 px-2 py-1.5">
            <div className="flex flex-wrap items-center gap-1">
              <Button
                type="button"
                size="icon-xs"
                variant="ghost"
                aria-label="Zoom out"
                onClick={handleZoomOut}
              >
                <ZoomOutIcon />
              </Button>
              <span className="min-w-11 text-center text-xs font-medium text-muted-foreground tabular-nums">
                {Math.round(zoom * 100)}%
              </span>
              <Button
                type="button"
                size="icon-xs"
                variant="ghost"
                aria-label="Zoom in"
                onClick={handleZoomIn}
              >
                <ZoomInIcon />
              </Button>

              <span
                aria-hidden="true"
                className="mx-1 h-4 w-px shrink-0 bg-border"
              />

              <Button
                type="button"
                size="icon-xs"
                variant="ghost"
                aria-label="Rotate left 90 degrees"
                onClick={() => adjustRotateBy(-90)}
              >
                <RotateCcwIcon />
              </Button>
              <Button
                type="button"
                size="icon-xs"
                variant="ghost"
                aria-label="Rotate right 90 degrees"
                onClick={() => adjustRotateBy(90)}
              >
                <RotateCwIcon />
              </Button>
              <Button
                type="button"
                size="icon-xs"
                variant={flipHorizontal ? "secondary" : "ghost"}
                aria-label="Flip horizontal"
                onClick={() => setFlipHorizontal((prev) => !prev)}
              >
                <FlipHorizontal2Icon />
              </Button>
              <Button
                type="button"
                size="icon-xs"
                variant={flipVertical ? "secondary" : "ghost"}
                aria-label="Flip vertical"
                onClick={() => setFlipVertical((prev) => !prev)}
              >
                <FlipVertical2Icon />
              </Button>
            </div>

            <div className="flex items-center gap-1">
              <Button
                type="button"
                size="icon-xs"
                variant="ghost"
                aria-label="Download edited image"
                onClick={downloadImage}
              >
                <DownloadIcon />
              </Button>
              <Button
                type="button"
                size="xs"
                variant="ghost"
                onClick={handleReset}
              >
                <Undo2Icon />
                Reset
              </Button>
            </div>
          </div>

          <div className="relative flex min-h-64 flex-1 items-center justify-center overflow-hidden rounded-2xl border border-border/80 bg-[radial-gradient(var(--color-border)_1px,transparent_1px)] bg-muted/20 [background-size:14px_14px] p-3 sm:min-h-88">
            <canvas
              ref={canvasRef}
              onPointerDown={handlePointerDown}
              onPointerUp={handlePointerUp}
              onPointerLeave={handlePointerUp}
              onPointerMove={handlePointerMove}
              onWheel={handleWheel}
              className={cn(
                "block max-h-[46vh] max-w-full touch-none object-contain select-none",
                mode === "draw"
                  ? "cursor-crosshair"
                  : isDragging
                    ? "cursor-grabbing"
                    : "cursor-grab",
              )}
            />
          </div>
        </div>

        <div className="flex flex-col border-t border-border/70 bg-muted/20 p-5 lg:border-t-0 lg:border-l">
          <Tabs
            value={activeTab}
            onValueChange={(nextTab) => {
              const tab = nextTab === "draw" ? "draw" : "adjust"
              setActiveTab(tab)
              setMode(tab === "draw" ? "draw" : "pan")
            }}
            className="flex flex-1 flex-col gap-4"
          >
            <TabsList className="grid w-full grid-cols-2">
              <TabsTrigger value="adjust">
                <SlidersHorizontalIcon />
                Adjust
              </TabsTrigger>
              <TabsTrigger value="draw">
                <PencilIcon />
                Draw
              </TabsTrigger>
            </TabsList>

            <TabsContent value="adjust" className="space-y-4 pt-1">
              <SliderControl
                label="Rotate"
                value={rotate}
                suffix="°"
                min={-180}
                max={180}
                onChange={setRotate}
              />
              <SliderControl
                label="Brightness"
                value={brightness}
                suffix="%"
                min={0}
                max={200}
                onChange={setBrightness}
              />
              <SliderControl
                label="Contrast"
                value={contrast}
                suffix="%"
                min={0}
                max={200}
                onChange={setContrast}
              />
              <SliderControl
                label="Saturation"
                value={saturate}
                suffix="%"
                min={0}
                max={200}
                onChange={setSaturate}
              />
              <SliderControl
                label="Grayscale"
                value={grayscale}
                suffix="%"
                min={0}
                max={100}
                onChange={setGrayscale}
              />
            </TabsContent>

            <TabsContent value="draw" className="space-y-5 pt-1">
              <div className="space-y-2.5">
                <div className="flex items-center justify-between">
                  <Label className="text-xs font-medium">Brush color</Label>
                  <span className="font-mono text-[11px] text-muted-foreground uppercase">
                    {lineColor}
                  </span>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  {BRUSH_PRESETS.map((swatch) => (
                    <button
                      key={swatch}
                      type="button"
                      aria-label={`Select color ${swatch}`}
                      onClick={() => {
                        setLineColor(swatch)
                        setMode("draw")
                      }}
                      className={cn(
                        "size-6 rounded-full border border-border/80 transition-transform hover:scale-105",
                        lineColor.toLowerCase() === swatch &&
                          "ring-2 ring-primary ring-offset-2 ring-offset-background",
                      )}
                      style={{ backgroundColor: swatch }}
                    />
                  ))}
                  <label className="relative flex size-6 cursor-pointer items-center justify-center overflow-hidden rounded-full border border-dashed border-border text-[10px] font-medium text-muted-foreground hover:border-primary">
                    +
                    <input
                      type="color"
                      aria-label="Custom brush color"
                      value={lineColor}
                      onChange={(event) => {
                        setLineColor(event.target.value)
                        setMode("draw")
                      }}
                      className="absolute inset-0 cursor-pointer opacity-0"
                    />
                  </label>
                </div>
              </div>

              <SliderControl
                label="Brush size"
                value={lineWidth}
                suffix="px"
                min={1}
                max={24}
                onChange={(nextWidth) => {
                  setLineWidth(nextWidth)
                  setMode("draw")
                }}
              />

              <p className="text-xs leading-relaxed text-muted-foreground">
                Drag directly on the canvas to draw. Switch back to the Adjust
                tab to pan, zoom, or tweak filters.
              </p>
            </TabsContent>
          </Tabs>
        </div>
      </div>

      <DialogFooter className="shrink-0 border-t border-border/70 bg-muted/15 px-6 py-4">
        <Button
          type="button"
          variant="outline"
          disabled={isSaving}
          onClick={onClose}
        >
          Cancel
        </Button>
        <Button
          type="button"
          disabled={isSaving}
          onClick={() => void handleSave()}
        >
          {isSaving ? <Spinner /> : <CheckIcon />}
          {isSaving ? "Saving..." : "Apply & Save"}
        </Button>
      </DialogFooter>
    </>
  )
}

interface SliderControlProps {
  label: string
  value: number
  suffix: string
  min: number
  max: number
  onChange: (value: number) => void
}

function SliderControl({
  label,
  value,
  suffix,
  min,
  max,
  onChange,
}: SliderControlProps) {
  const [draggingValue, setDraggingValue] = useState<number | null>(null)
  const lastEmitTimeRef = useRef(0)
  const pendingTimerRef = useRef<number | null>(null)
  const latestValueRef = useRef(value)

  useEffect(() => {
    return () => {
      if (pendingTimerRef.current !== null) {
        window.clearTimeout(pendingTimerRef.current)
      }
    }
  }, [])

  const scheduleEmit = (scalar: number) => {
    latestValueRef.current = scalar
    const now = performance.now()
    const elapsed = now - lastEmitTimeRef.current
    if (elapsed >= SLIDER_THROTTLE_MS) {
      lastEmitTimeRef.current = now
      onChange(scalar)
      return
    }
    if (pendingTimerRef.current !== null) {
      window.clearTimeout(pendingTimerRef.current)
    }
    pendingTimerRef.current = window.setTimeout(() => {
      pendingTimerRef.current = null
      lastEmitTimeRef.current = performance.now()
      onChange(latestValueRef.current)
    }, SLIDER_THROTTLE_MS - elapsed)
  }

  const displayed = draggingValue ?? value

  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between text-xs">
        <Label className="text-xs font-medium">{label}</Label>
        <span className="text-muted-foreground tabular-nums">
          {displayed}
          {suffix}
        </span>
      </div>
      <Slider
        value={[displayed]}
        min={min}
        max={max}
        onValueChange={(nextValue) => {
          const scalar = Array.isArray(nextValue) ? nextValue[0] : nextValue
          if (typeof scalar === "number" && Number.isFinite(scalar)) {
            setDraggingValue(scalar)
            scheduleEmit(scalar)
          }
        }}
        onValueCommitted={(committed) => {
          if (pendingTimerRef.current !== null) {
            window.clearTimeout(pendingTimerRef.current)
            pendingTimerRef.current = null
          }
          const scalar = Array.isArray(committed) ? committed[0] : committed
          setDraggingValue(null)
          if (typeof scalar === "number" && Number.isFinite(scalar)) {
            lastEmitTimeRef.current = performance.now()
            onChange(scalar)
          }
        }}
      />
    </div>
  )
}
