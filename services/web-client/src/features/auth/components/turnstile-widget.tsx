import { useCallback, useEffect, useRef, useState } from "react"
import { AlertCircleIcon } from "lucide-react"
import { useTheme } from "@/components/theme-provider"
import { Skeleton } from "@/components/ui/skeleton"
import { useCaptchaConfigQuery } from "@/features/auth/hooks/use-auth-queries"

interface TurnstileRenderOptions {
  sitekey: string
  action?: string
  theme?: "light" | "dark" | "auto"
  size?: "normal" | "compact" | "flexible"
  callback?: (token: string) => void
  "expired-callback"?: () => void
  "error-callback"?: () => void
}

interface TurnstileApi {
  render: (container: HTMLElement, options: TurnstileRenderOptions) => string
  reset: (widgetId?: string) => void
  remove: (widgetId: string) => void
}

declare global {
  interface Window {
    turnstile?: TurnstileApi
  }
}

const TURNSTILE_SCRIPT_SRC =
  "https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit"

let turnstileLoadPromise: Promise<TurnstileApi> | null = null

function loadTurnstileScript(): Promise<TurnstileApi> {
  if (typeof window === "undefined") {
    return Promise.reject(new Error("Turnstile requires a browser environment"))
  }
  if (window.turnstile) {
    return Promise.resolve(window.turnstile)
  }
  if (turnstileLoadPromise) {
    return turnstileLoadPromise
  }

  turnstileLoadPromise = new Promise<TurnstileApi>((resolve, reject) => {
    const existing = document.querySelector<HTMLScriptElement>(
      `script[src="${TURNSTILE_SCRIPT_SRC}"]`,
    )
    if (existing) {
      const checkReady = () => {
        if (window.turnstile) {
          resolve(window.turnstile)
        }
      }
      existing.addEventListener("load", checkReady, { once: true })
      existing.addEventListener(
        "error",
        () => {
          turnstileLoadPromise = null
          reject(new Error("Failed to load Cloudflare Turnstile"))
        },
        { once: true },
      )
      return
    }

    const script = document.createElement("script")
    script.src = TURNSTILE_SCRIPT_SRC
    script.async = true
    script.defer = true
    script.onload = () => {
      if (window.turnstile) {
        resolve(window.turnstile)
      } else {
        turnstileLoadPromise = null
        reject(new Error("Turnstile global API unavailable after load"))
      }
    }
    script.onerror = () => {
      turnstileLoadPromise = null
      reject(new Error("Failed to load Cloudflare Turnstile"))
    }
    document.head.appendChild(script)
  })

  return turnstileLoadPromise
}

export function useTurnstileCaptcha() {
  const configQuery = useCaptchaConfigQuery()
  const [token, setToken] = useState<string | null>(null)
  const [resetCounter, setResetCounter] = useState(0)

  const enabled = Boolean(
    configQuery.data?.enabled &&
      configQuery.data?.siteKey &&
      configQuery.data.provider === "turnstile",
  )

  const reset = useCallback(() => {
    setToken(null)
    setResetCounter((prev) => prev + 1)
  }, [])

  return {
    enabled,
    siteKey: configQuery.data?.siteKey ?? null,
    isLoadingConfig: configQuery.isPending,
    token,
    setToken,
    resetCounter,
    reset,
  }
}

interface TurnstileWidgetProps {
  enabled: boolean
  siteKey: string | null
  action: string
  resetCounter: number
  onTokenChange: (token: string | null) => void
}

/**
 * Explicit-render Cloudflare Turnstile widget synchronized with the app theme.
 */
export function TurnstileWidget({
  enabled,
  siteKey,
  action,
  resetCounter,
  onTokenChange,
}: TurnstileWidgetProps) {
  const { theme } = useTheme()
  const containerRef = useRef<HTMLDivElement | null>(null)
  const widgetIdRef = useRef<string | null>(null)
  const onTokenChangeRef = useRef(onTokenChange)
  const [isReady, setIsReady] = useState(false)
  const [loadFailed, setLoadFailed] = useState(false)

  useEffect(() => {
    onTokenChangeRef.current = onTokenChange
  }, [onTokenChange])

  const resolvedTheme: "light" | "dark" =
    theme === "dark" ||
    (theme === "system" &&
      typeof window !== "undefined" &&
      window.matchMedia("(prefers-color-scheme: dark)").matches)
      ? "dark"
      : "light"

  useEffect(() => {
    if (!enabled || !siteKey) {
      return
    }

    let cancelled = false

    loadTurnstileScript()
      .then((api) => {
        if (cancelled || !containerRef.current) {
          return
        }
        setLoadFailed(false)
        const widgetId = api.render(containerRef.current, {
          sitekey: siteKey,
          action,
          theme: resolvedTheme,
          size: "flexible",
          callback: (nextToken) => {
            onTokenChangeRef.current(nextToken)
          },
          "expired-callback": () => {
            onTokenChangeRef.current(null)
          },
          "error-callback": () => {
            onTokenChangeRef.current(null)
          },
        })
        widgetIdRef.current = widgetId
        setIsReady(true)
      })
      .catch(() => {
        if (!cancelled) {
          setLoadFailed(true)
          onTokenChangeRef.current(null)
        }
      })

    return () => {
      cancelled = true
      if (widgetIdRef.current && window.turnstile) {
        try {
          window.turnstile.remove(widgetIdRef.current)
        } catch {
          // Widget container already torn down.
        }
      }
      widgetIdRef.current = null
      setIsReady(false)
    }
  }, [enabled, siteKey, action, resolvedTheme])

  useEffect(() => {
    if (resetCounter === 0) {
      return
    }
    if (widgetIdRef.current && window.turnstile) {
      try {
        window.turnstile.reset(widgetIdRef.current)
      } catch {
        // Ignore reset failures during teardown.
      }
    }
  }, [resetCounter])

  if (!enabled || !siteKey) {
    return null
  }

  return (
    <div className="space-y-1.5">
      {!isReady && !loadFailed && (
        <Skeleton className="h-[65px] w-full rounded-xl" />
      )}
      <div
        ref={containerRef}
        className={!isReady && !loadFailed ? "sr-only" : undefined}
      />
      {loadFailed && (
        <p
          role="alert"
          className="flex items-start gap-1.5 text-xs text-destructive"
        >
          <AlertCircleIcon className="mt-0.5 size-3.5 shrink-0" />
          <span>
            Unable to load security verification widget. Please refresh or allow
            Cloudflare Turnstile.
          </span>
        </p>
      )}
    </div>
  )
}
