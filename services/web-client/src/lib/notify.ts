import type { ReactNode } from "react"
import { toast } from "@/components/ui/toast"

type ToastType = "success" | "error" | "info" | "warning" | "loading"

export interface NotifyOptions {
  id?: string
  description?: ReactNode
  timeout?: number
  priority?: "low" | "high"
  actionProps?: React.ComponentPropsWithoutRef<"button">
}

function addTypedToast(
  type: ToastType,
  title: ReactNode,
  options?: NotifyOptions,
): string {
  return toast.add({
    type,
    title,
    priority:
      options?.priority ??
      (type === "error" || type === "warning" ? "high" : "low"),
    ...options,
  })
}

/**
 * Convenience helpers over the shared Base UI toast manager.
 */
export const notify = {
  success: (title: ReactNode, options?: NotifyOptions) =>
    addTypedToast("success", title, options),
  error: (title: ReactNode, options?: NotifyOptions) =>
    addTypedToast("error", title, options),
  info: (title: ReactNode, options?: NotifyOptions) =>
    addTypedToast("info", title, options),
  warning: (title: ReactNode, options?: NotifyOptions) =>
    addTypedToast("warning", title, options),
  loading: (title: ReactNode, options?: NotifyOptions) =>
    addTypedToast("loading", title, { timeout: 0, ...options }),
  promise: toast.promise.bind(toast),
  dismiss: toast.close.bind(toast),
}
