export type UnauthorizedReason = "expired" | "disabled"

type UnauthorizedListener = (reason: UnauthorizedReason) => void

let accessToken: string | null = null
const listeners = new Set<UnauthorizedListener>()

export function getAccessToken(): string | null {
  return accessToken
}

export function setAccessToken(token: string | null): void {
  accessToken = token
}

export function clearAccessToken(): void {
  accessToken = null
}

export function subscribeUnauthorized(listener: UnauthorizedListener): () => void {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

export function notifyUnauthorized(reason: UnauthorizedReason = "expired"): void {
  clearAccessToken()
  for (const listener of listeners) {
    listener(reason)
  }
}
