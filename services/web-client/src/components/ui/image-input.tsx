import * as React from "react"
import { ImageIcon, PencilIcon, UploadIcon, XIcon } from "lucide-react"
import { cn } from "cn"
import {
  InputGroup,
  InputGroupAddon,
  InputGroupButton,
} from "@/components/ui/input-group"

const LazyPhotoEditorDialog = React.lazy(() =>
  import("@/components/ui/photo-editor-dialog").then((m) => ({
    default: m.PhotoEditorDialog,
  })),
)

function formatFileSize(bytes: number): string {
  if (bytes < 1024) {
    return `${bytes} B`
  }
  const kb = bytes / 1024
  if (kb < 1024) {
    return `${kb < 10 ? kb.toFixed(1) : Math.round(kb)} KB`
  }
  return `${(kb / 1024).toFixed(1)} MB`
}

function isAcceptedImageFile(file: File, accept: string): boolean {
  if (!file.type.startsWith("image/")) {
    return false
  }
  const tokens = accept
    .split(",")
    .map((item) => item.trim().toLowerCase())
    .filter(Boolean)
  if (tokens.length === 0 || tokens.includes("image/*")) {
    return true
  }
  const mime = file.type.toLowerCase()
  const ext = `.${file.name.split(".").pop()?.toLowerCase() ?? ""}`
  return tokens.some((token) =>
    token.endsWith("/*")
      ? mime.startsWith(token.slice(0, -1))
      : token.startsWith(".")
        ? ext === token
        : mime === token,
  )
}

export interface ImageInputProps {
  id?: string
  name?: string
  value?: File | null
  defaultValue?: File | null
  accept?: string
  maxSizeBytes?: number
  placeholder?: string
  editorTitle?: string
  editorDescription?: string
  disabled?: boolean
  required?: boolean
  className?: string
  "aria-invalid"?: boolean
  "aria-describedby"?: string
  onChange?: (file: File | null) => void
  onBlur?: () => void
  onInvalidFile?: (message: string) => void
}

/**
 * Shadcn single-image input styled like `Input` / `InputGroup`.
 * Accepts only image files, opens a `react-photo-editor` dialog on selection,
 * and updates its File state once edits are applied.
 */
function ImageInput({
  id,
  name,
  value,
  defaultValue = null,
  accept = "image/*",
  maxSizeBytes,
  placeholder = "Choose an image...",
  editorTitle,
  editorDescription,
  disabled = false,
  required = false,
  className,
  "aria-invalid": ariaInvalid,
  "aria-describedby": ariaDescribedBy,
  onChange,
  onBlur,
  onInvalidFile,
}: ImageInputProps) {
  const fileInputRef = React.useRef<HTMLInputElement | null>(null)
  const isControlled = value !== undefined
  const [internalValue, setInternalValue] = React.useState<File | null>(
    defaultValue,
  )
  const currentFile = isControlled ? value : internalValue

  const [isDraggingOver, setIsDraggingOver] = React.useState(false)
  const [draftFile, setDraftFile] = React.useState<File | null>(null)
  const [editorOpen, setEditorOpen] = React.useState(false)
  const [editorSessionKey, setEditorSessionKey] = React.useState(0)
  const [localError, setLocalError] = React.useState<string | null>(null)

  const previewUrl = React.useMemo(
    () => (currentFile ? URL.createObjectURL(currentFile) : null),
    [currentFile],
  )

  React.useEffect(() => {
    if (!previewUrl) {
      return
    }
    return () => {
      URL.revokeObjectURL(previewUrl)
    }
  }, [previewUrl])

  const commitFile = (nextFile: File | null) => {
    if (!isControlled) {
      setInternalValue(nextFile)
    }
    onChange?.(nextFile)
    onBlur?.()
  }

  const openPicker = () => {
    if (disabled) {
      return
    }
    fileInputRef.current?.click()
  }

  const openEditorWithFile = (fileToEdit: File) => {
    setDraftFile(fileToEdit)
    setEditorSessionKey((prev) => prev + 1)
    setEditorOpen(true)
  }

  const handleCandidateFile = (candidate: File | undefined | null) => {
    if (!candidate) {
      return
    }
    if (!isAcceptedImageFile(candidate, accept)) {
      const msg = "Only image files are supported."
      setLocalError(msg)
      onInvalidFile?.(msg)
      return
    }
    if (maxSizeBytes && candidate.size > maxSizeBytes) {
      const msg = `Image must be smaller than ${formatFileSize(maxSizeBytes)}.`
      setLocalError(msg)
      onInvalidFile?.(msg)
      return
    }
    setLocalError(null)
    openEditorWithFile(candidate)
  }

  const handleInputChange = (event: React.ChangeEvent<HTMLInputElement>) => {
    const picked = event.target.files?.[0]
    event.target.value = ""
    handleCandidateFile(picked)
  }

  const handleDrop = (event: React.DragEvent<HTMLDivElement>) => {
    event.preventDefault()
    event.stopPropagation()
    setIsDraggingOver(false)
    if (disabled) {
      return
    }
    handleCandidateFile(event.dataTransfer.files?.[0])
  }

  const handleClear = () => {
    if (disabled) {
      return
    }
    setLocalError(null)
    if (fileInputRef.current) {
      fileInputRef.current.value = ""
    }
    commitFile(null)
  }

  const effectiveInvalid = Boolean(ariaInvalid || localError)
  const displayValue = currentFile
    ? `${currentFile.name} (${formatFileSize(currentFile.size)})`
    : ""

  return (
    <div className="space-y-1.5">
      <InputGroup
        data-slot="image-input"
        data-disabled={disabled || undefined}
        aria-disabled={disabled || undefined}
        onDragOver={(event) => {
          event.preventDefault()
          if (!disabled) {
            setIsDraggingOver(true)
          }
        }}
        onDragLeave={() => setIsDraggingOver(false)}
        onDrop={handleDrop}
        className={cn(
          isDraggingOver &&
            "border-primary/60 bg-primary/5 ring-3 ring-primary/20",
          disabled && "pointer-events-none cursor-not-allowed opacity-50",
          className,
        )}
      >
        <input
          ref={fileInputRef}
          id={id}
          name={name}
          type="file"
          accept={accept}
          required={required && !currentFile}
          disabled={disabled}
          tabIndex={-1}
          aria-hidden="true"
          className="sr-only"
          onChange={handleInputChange}
        />

        <InputGroupAddon align="inline-start">
          {currentFile && previewUrl ? (
            <img
              src={previewUrl}
              alt={currentFile.name}
              className="size-5 rounded-md border border-border/70 object-cover"
            />
          ) : (
            <ImageIcon />
          )}
        </InputGroupAddon>

        <button
          type="button"
          data-slot="input-group-control"
          disabled={disabled}
          aria-invalid={effectiveInvalid || undefined}
          aria-describedby={ariaDescribedBy}
          aria-label={
            currentFile ? `Selected image: ${currentFile.name}` : placeholder
          }
          onBlur={onBlur}
          onClick={openPicker}
          className={cn(
            "flex h-full min-w-0 flex-1 cursor-pointer items-center truncate bg-transparent px-2.5 text-left text-base outline-none select-none md:text-sm",
            !currentFile && "text-muted-foreground",
          )}
        >
          <span className="truncate">
            {currentFile ? displayValue : placeholder}
          </span>
        </button>

        <InputGroupAddon align="inline-end">
          {currentFile ? (
            <>
              <InputGroupButton
                disabled={disabled}
                aria-label="Edit image"
                onClick={() => openEditorWithFile(currentFile)}
              >
                <PencilIcon />
                <span>Edit</span>
              </InputGroupButton>
              <InputGroupButton
                size="icon-xs"
                disabled={disabled}
                aria-label="Remove image"
                onClick={handleClear}
              >
                <XIcon />
              </InputGroupButton>
            </>
          ) : (
            <InputGroupButton disabled={disabled} onClick={openPicker}>
              <UploadIcon />
              <span>Choose</span>
            </InputGroupButton>
          )}
        </InputGroupAddon>
      </InputGroup>

      {localError && (
        <p role="alert" className="px-3 text-xs text-destructive">
          {localError}
        </p>
      )}

      {editorOpen && draftFile !== null && (
        <React.Suspense fallback={null}>
          <LazyPhotoEditorDialog
            open
            file={draftFile}
            sessionKey={editorSessionKey}
            title={editorTitle}
            description={editorDescription}
            onOpenChange={(nextOpen) => {
              setEditorOpen(nextOpen)
              if (!nextOpen) {
                setDraftFile(null)
              }
            }}
            onSave={(editedFile) => {
              setLocalError(null)
              commitFile(editedFile)
            }}
          />
        </React.Suspense>
      )}
    </div>
  )
}

export { ImageInput }
