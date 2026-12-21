/**
 * Drives a frame-rate-independent fluid inertia loop updating `--cursor-*` and
 * `--trail-*` CSS variables on `document.body`, creating a liquid wake effect
 * with zero React re-renders and zero idle rAF work once settled.
 */
export function initCursorGlow(): () => void {
  if (typeof window === "undefined") {
    return () => {}
  }

  const prefersReducedMotion = window.matchMedia(
    "(prefers-reduced-motion: reduce)",
  ).matches
  if (prefersReducedMotion) {
    return () => {}
  }

  let frameId: number | null = null
  let lastTimestamp = 0

  let targetX = window.innerWidth * 0.5
  let targetY = window.innerHeight * 0.25
  let cursorX = targetX
  let cursorY = targetY
  let trailX = targetX
  let trailY = targetY
  let hasInteracted = false

  const setVars = () => {
    const style = document.body.style
    style.setProperty("--cursor-x", `${cursorX.toFixed(1)}px`)
    style.setProperty("--cursor-y", `${cursorY.toFixed(1)}px`)
    style.setProperty("--trail-x", `${trailX.toFixed(1)}px`)
    style.setProperty("--trail-y", `${trailY.toFixed(1)}px`)
  }

  const tick = (now: number) => {
    const dt = lastTimestamp ? Math.min((now - lastTimestamp) / 1000, 0.05) : 1 / 60
    lastTimestamp = now

    const leadEase = 1 - Math.exp(-9 * dt)
    const trailEase = 1 - Math.exp(-4.2 * dt)

    cursorX += (targetX - cursorX) * leadEase
    cursorY += (targetY - cursorY) * leadEase
    trailX += (targetX - trailX) * trailEase
    trailY += (targetY - trailY) * trailEase

    setVars()

    const leadRemaining = Math.hypot(targetX - cursorX, targetY - cursorY)
    const trailRemaining = Math.hypot(targetX - trailX, targetY - trailY)

    if (leadRemaining > 0.35 || trailRemaining > 0.35) {
      frameId = window.requestAnimationFrame(tick)
    } else {
      cursorX = targetX
      cursorY = targetY
      trailX = targetX
      trailY = targetY
      setVars()
      frameId = null
      lastTimestamp = 0
    }
  }

  const ensureRunning = () => {
    if (frameId === null) {
      lastTimestamp = 0
      frameId = window.requestAnimationFrame(tick)
    }
  }

  const handlePointerMove = (event: PointerEvent) => {
    targetX = event.clientX
    targetY = event.clientY

    if (!hasInteracted) {
      hasInteracted = true
      cursorX = targetX
      cursorY = targetY
      trailX = targetX
      trailY = targetY
      setVars()
    }

    document.body.style.setProperty("--cursor-active", "1")
    ensureRunning()
  }

  const handlePointerLeave = () => {
    document.body.style.setProperty("--cursor-active", "0")
  }

  window.addEventListener("pointermove", handlePointerMove, { passive: true })
  document.documentElement.addEventListener("mouseleave", handlePointerLeave)

  return () => {
    if (frameId !== null) {
      window.cancelAnimationFrame(frameId)
    }
    window.removeEventListener("pointermove", handlePointerMove)
    document.documentElement.removeEventListener(
      "mouseleave",
      handlePointerLeave,
    )
  }
}
