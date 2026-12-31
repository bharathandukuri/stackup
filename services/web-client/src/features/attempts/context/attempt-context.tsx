import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react"
import {
  getAttemptStatusApi,
  resumeAttemptApi,
  saveAnswerApi,
  submitAttemptApi,
} from "@/features/attempts/api/attempts-api"
import type {
  AttemptSessionResponse,
  AttemptSubmitResponse,
  McqAnswerPayload,
  SanitizedQuestion,
} from "@/features/attempts/types/attempt"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"

export type SaveSyncStatus = "idle" | "saving" | "saved" | "error"

export type AttemptTerminalBlock =
  | null
  | {
      kind: "TAKEN_OVER" | "STOPPED" | "TERMINATED" | "EXPIRED" | "FINALIZED"
      message: string
    }

interface AttemptContextValue {
  session: AttemptSessionResponse | null
  isLoading: boolean
  loadError: string | null
  terminalBlock: AttemptTerminalBlock
  answersByQuestion: Record<string, McqAnswerPayload>
  saveStatus: SaveSyncStatus
  saveErrorMessage: string | null
  failedQuestions: SanitizedQuestion[]
  lastSavedAt: string | null
  remainingMs: number | null
  isLocked: boolean
  isSubmitting: boolean
  submitError: string | null
  submittedResult: AttemptSubmitResponse | null
  updateAnswer: (question: SanitizedQuestion, payload: McqAnswerPayload) => void
  retryFailedSaves: () => Promise<SanitizedQuestion[]>
  submitAttempt: (options?: {
    ignoreFailedSaves?: boolean
  }) => Promise<AttemptSubmitResponse | null>
  reloadSession: () => Promise<void>
}

const AttemptContext = createContext<AttemptContextValue | null>(null)

const MAX_AUTO_RETRIES = 2
const RETRY_DELAY_MS = 400
export const DEFAULT_STATUS_POLL_MS = 30_000

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

export function AttemptProvider({
  attemptId,
  statusPollIntervalMs = DEFAULT_STATUS_POLL_MS,
  children,
}: {
  attemptId: string
  statusPollIntervalMs?: number
  children: ReactNode
}) {
  const [session, setSession] = useState<AttemptSessionResponse | null>(null)
  const [isLoading, setIsLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [terminalBlock, setTerminalBlock] = useState<AttemptTerminalBlock>(null)
  const [answersByQuestion, setAnswersByQuestion] = useState<
    Record<string, McqAnswerPayload>
  >({})
  const [saveStatus, setSaveStatus] = useState<SaveSyncStatus>("idle")
  const [saveErrorMessage, setSaveErrorMessage] = useState<string | null>(null)
  const [failedQuestions, setFailedQuestions] = useState<SanitizedQuestion[]>(
    [],
  )
  const [lastSavedAt, setLastSavedAt] = useState<string | null>(null)
  const [remainingMs, setRemainingMs] = useState<number | null>(null)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [submittedResult, setSubmittedResult] =
    useState<AttemptSubmitResponse | null>(null)

  // Memory-only sessionId and sequence tracking (never persisted to storage)
  const sessionIdRef = useRef<string | null>(null)
  const serverOffsetMsRef = useRef<number>(0)
  const latestSeqByQuestionRef = useRef<Record<string, number>>({})
  const inFlightQuestionsRef = useRef<Set<string>>(new Set())
  const failedQuestionsRef = useRef<
    Record<string, { question: SanitizedQuestion; payload: McqAnswerPayload }>
  >({})
  const saveChainByQuestionRef = useRef<Record<string, Promise<void>>>({})
  const autoSubmitTriggeredRef = useRef(false)
  const mountedRef = useRef(true)

  useEffect(() => {
    mountedRef.current = true
    return () => {
      mountedRef.current = false
    }
  }, [])

  const applySession = useCallback((data: AttemptSessionResponse) => {
    sessionIdRef.current = data.sessionId
    const serverMs = Date.parse(data.serverTime)
    serverOffsetMsRef.current = Number.isFinite(serverMs)
      ? serverMs - Date.now()
      : 0

    const restoredAnswers: Record<string, McqAnswerPayload> = {}
    const restoredSeqs: Record<string, number> = {}
    for (const item of data.answers) {
      restoredAnswers[item.questionSnapshotId] = item.answerPayload
      restoredSeqs[item.questionSnapshotId] = item.clientSeq
    }

    latestSeqByQuestionRef.current = restoredSeqs
    inFlightQuestionsRef.current.clear()
    failedQuestionsRef.current = {}
    saveChainByQuestionRef.current = {}
    autoSubmitTriggeredRef.current = false

    setSession(data)
    setAnswersByQuestion(restoredAnswers)
    setTerminalBlock(null)
    setLoadError(null)
    setSaveErrorMessage(null)
    setFailedQuestions([])
    setSubmitError(null)
    setSubmittedResult(null)
    setSaveStatus(data.answers.length > 0 ? "saved" : "idle")

    const deadlineMs = Date.parse(data.deadlineAt)
    if (Number.isFinite(deadlineMs)) {
      setRemainingMs(
        Math.max(0, deadlineMs - (Date.now() + serverOffsetMsRef.current)),
      )
    }
  }, [])

  const mapErrorToTerminalBlock = useCallback(
    (code: string | undefined, message: string): AttemptTerminalBlock => {
      switch (code) {
        case API_ERROR_CODES.ATTEMPT_SESSION_TAKEN_OVER:
          return { kind: "TAKEN_OVER", message }
        case API_ERROR_CODES.ASSESSMENT_STOPPED:
          return { kind: "STOPPED", message }
        case API_ERROR_CODES.ATTEMPT_TERMINATED:
          return { kind: "TERMINATED", message }
        case API_ERROR_CODES.ATTEMPT_EXPIRED:
          return { kind: "EXPIRED", message }
        case API_ERROR_CODES.ATTEMPT_ALREADY_FINALIZED:
          return { kind: "FINALIZED", message }
        default:
          return null
      }
    },
    [],
  )

  const reloadSession = useCallback(async () => {
    setIsLoading(true)
    setLoadError(null)
    try {
      const data = await resumeAttemptApi(attemptId)
      if (!mountedRef.current) {
        return
      }
      applySession(data)
    } catch (err) {
      if (!mountedRef.current) {
        return
      }
      const parsed = parseApiError(err)
      const block = mapErrorToTerminalBlock(parsed.code, parsed.message)
      if (block) {
        setTerminalBlock(block)
      } else {
        setLoadError(parsed.message)
      }
    } finally {
      if (mountedRef.current) {
        setIsLoading(false)
      }
    }
  }, [attemptId, applySession, mapErrorToTerminalBlock])

  useEffect(() => {
    let cancelled = false
    resumeAttemptApi(attemptId)
      .then((data) => {
        if (!cancelled && mountedRef.current) {
          applySession(data)
        }
      })
      .catch((err) => {
        if (cancelled || !mountedRef.current) {
          return
        }
        const parsed = parseApiError(err)
        const block = mapErrorToTerminalBlock(parsed.code, parsed.message)
        if (block) {
          setTerminalBlock(block)
        } else {
          setLoadError(parsed.message)
        }
      })
      .finally(() => {
        if (!cancelled && mountedRef.current) {
          setIsLoading(false)
        }
      })
    return () => {
      cancelled = true
    }
  }, [attemptId, applySession, mapErrorToTerminalBlock])

  // Server-time-aligned countdown tick
  useEffect(() => {
    if (!session || terminalBlock || submittedResult) {
      return
    }
    const deadlineMs = Date.parse(session.deadlineAt)
    if (!Number.isFinite(deadlineMs)) {
      return
    }

    const updateRemaining = () => {
      const next = Math.max(
        0,
        deadlineMs - (Date.now() + serverOffsetMsRef.current),
      )
      setRemainingMs(next)
    }

    updateRemaining()
    const id = window.setInterval(updateRemaining, 1000)
    return () => window.clearInterval(id)
  }, [session, terminalBlock, submittedResult])

  // Poll attempt status roughly every 30s so admin stop or removal is noticed even when idle
  useEffect(() => {
    if (!session || terminalBlock || submittedResult) {
      return
    }

    const pollStatus = async () => {
      try {
        const statusRes = await getAttemptStatusApi(attemptId)
        if (!mountedRef.current) {
          return
        }
        const serverMs = Date.parse(statusRes.serverTime)
        if (Number.isFinite(serverMs)) {
          serverOffsetMsRef.current = serverMs - Date.now()
        }

        switch (statusRes.status) {
          case "STOPPED":
            sessionIdRef.current = null
            setTerminalBlock({
              kind: "STOPPED",
              message: "This assessment has been stopped by an administrator.",
            })
            break
          case "TERMINATED":
            sessionIdRef.current = null
            setTerminalBlock({
              kind: "TERMINATED",
              message: "Your attempt was terminated by an administrator.",
            })
            break
          case "EXPIRED":
            sessionIdRef.current = null
            setTerminalBlock({
              kind: "EXPIRED",
              message: "Your attempt deadline has expired.",
            })
            break
          case "SUBMITTED":
          case "RESET":
            sessionIdRef.current = null
            setTerminalBlock({
              kind: "FINALIZED",
              message: "This attempt has already been finalized.",
            })
            break
          default:
            break
        }
      } catch {
        // Ignore transient poll errors; next tick will retry
      }
    }

    const id = window.setInterval(() => {
      void pollStatus()
    }, statusPollIntervalMs)
    return () => window.clearInterval(id)
  }, [attemptId, session, terminalBlock, submittedResult, statusPollIntervalMs])

  // Warn before closing tab while anything is unsaved
  useEffect(() => {
    const hasUnsaved =
      (saveStatus === "saving" || saveStatus === "error") &&
      !terminalBlock &&
      !submittedResult

    if (!hasUnsaved) {
      return
    }

    const handleBeforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault()
      event.returnValue = ""
    }

    window.addEventListener("beforeunload", handleBeforeUnload)
    return () => window.removeEventListener("beforeunload", handleBeforeUnload)
  }, [saveStatus, terminalBlock, submittedResult])

  const syncSaveStatus = useCallback(() => {
    const failedList = Object.values(failedQuestionsRef.current)
      .map((entry) => entry.question)
      .sort((a, b) => a.questionOrder - b.questionOrder)
    setFailedQuestions(failedList)

    if (failedList.length > 0) {
      setSaveStatus("error")
      return
    }
    if (inFlightQuestionsRef.current.size > 0) {
      setSaveStatus("saving")
      return
    }
    setSaveStatus("saved")
  }, [])

  const dispatchSaveWithRetry = useCallback(
    async (
      question: SanitizedQuestion,
      payload: McqAnswerPayload,
      seq: number,
      activeSessionId: string,
    ) => {
      const qId = question.questionSnapshotId
      inFlightQuestionsRef.current.add(qId)
      delete failedQuestionsRef.current[qId]
      setSaveErrorMessage(null)
      syncSaveStatus()

      for (let attempt = 0; attempt <= MAX_AUTO_RETRIES; attempt++) {
        if ((latestSeqByQuestionRef.current[qId] ?? 0) > seq) {
          inFlightQuestionsRef.current.delete(qId)
          syncSaveStatus()
          return
        }

        try {
          const res = await saveAnswerApi(attemptId, qId, {
            sessionId: activeSessionId,
            clientSeq: seq,
            questionType: question.questionType,
            answerPayload: payload,
          })
          if (!mountedRef.current) {
            return
          }
          if ((latestSeqByQuestionRef.current[qId] ?? 0) === seq) {
            inFlightQuestionsRef.current.delete(qId)
            setLastSavedAt(res.savedAt)
            syncSaveStatus()
          }
          return
        } catch (err) {
          if (!mountedRef.current) {
            return
          }
          const parsed = parseApiError(err)

          if (parsed.code === API_ERROR_CODES.ATTEMPT_STALE_WRITE) {
            if ((latestSeqByQuestionRef.current[qId] ?? 0) > seq) {
              inFlightQuestionsRef.current.delete(qId)
              syncSaveStatus()
              return
            }
            inFlightQuestionsRef.current.delete(qId)
            failedQuestionsRef.current[qId] = { question, payload }
            setSaveErrorMessage(parsed.message)
            syncSaveStatus()
            return
          }

          const block = mapErrorToTerminalBlock(parsed.code, parsed.message)
          if (block) {
            inFlightQuestionsRef.current.delete(qId)
            sessionIdRef.current = null
            setTerminalBlock(block)
            return
          }

          if (attempt < MAX_AUTO_RETRIES) {
            await sleep(RETRY_DELAY_MS * (attempt + 1))
            continue
          }

          inFlightQuestionsRef.current.delete(qId)
          failedQuestionsRef.current[qId] = { question, payload }
          setSaveErrorMessage(parsed.message || "Could not save your answer.")
          syncSaveStatus()
          return
        }
      }
    },
    [attemptId, mapErrorToTerminalBlock, syncSaveStatus],
  )

  const enqueueSave = useCallback(
    (question: SanitizedQuestion, payload: McqAnswerPayload) => {
      const activeSessionId = sessionIdRef.current
      if (!activeSessionId || terminalBlock) {
        return
      }
      const qId = question.questionSnapshotId
      const nextSeq = (latestSeqByQuestionRef.current[qId] ?? 0) + 1
      latestSeqByQuestionRef.current[qId] = nextSeq

      const priorChain =
        saveChainByQuestionRef.current[qId] ?? Promise.resolve()
      saveChainByQuestionRef.current[qId] = priorChain.then(() =>
        dispatchSaveWithRetry(question, payload, nextSeq, activeSessionId),
      )
    },
    [dispatchSaveWithRetry, terminalBlock],
  )

  const updateAnswer = useCallback(
    (question: SanitizedQuestion, payload: McqAnswerPayload) => {
      if (!sessionIdRef.current || terminalBlock || submittedResult) {
        return
      }
      const qId = question.questionSnapshotId
      setAnswersByQuestion((prev) => ({
        ...prev,
        [qId]: payload,
      }))
      enqueueSave(question, payload)
    },
    [enqueueSave, terminalBlock, submittedResult],
  )

  const waitForAllSaves = useCallback(async (): Promise<
    SanitizedQuestion[]
  > => {
    await Promise.all(Object.values(saveChainByQuestionRef.current))
    return Object.values(failedQuestionsRef.current)
      .map((entry) => entry.question)
      .sort((a, b) => a.questionOrder - b.questionOrder)
  }, [])

  const retryFailedSaves = useCallback(async (): Promise<
    SanitizedQuestion[]
  > => {
    const failedEntries = Object.values(failedQuestionsRef.current)
    for (const entry of failedEntries) {
      enqueueSave(entry.question, entry.payload)
    }
    return waitForAllSaves()
  }, [enqueueSave, waitForAllSaves])

  const submitAttempt = useCallback(
    async (options?: {
      ignoreFailedSaves?: boolean
    }): Promise<AttemptSubmitResponse | null> => {
      const activeSessionId = sessionIdRef.current
      if (!activeSessionId || terminalBlock) {
        return null
      }

      setIsSubmitting(true)
      setSubmitError(null)
      try {
        const remainingFailed = await waitForAllSaves()
        if (!mountedRef.current) {
          return null
        }

        if (remainingFailed.length > 0 && !options?.ignoreFailedSaves) {
          const labels = remainingFailed
            .map((q) => `Question ${q.questionOrder + 1}`)
            .join(", ")
          setSubmitError(
            `Could not save ${labels}. Retry saving before submitting.`,
          )
          return null
        }

        const result = await submitAttemptApi(attemptId, activeSessionId)
        if (!mountedRef.current) {
          return null
        }
        sessionIdRef.current = null
        setSubmittedResult(result)
        return result
      } catch (err) {
        if (!mountedRef.current) {
          return null
        }
        const parsed = parseApiError(err)
        const block = mapErrorToTerminalBlock(parsed.code, parsed.message)
        if (block) {
          sessionIdRef.current = null
          setTerminalBlock(block)
        } else {
          setSubmitError(parsed.message || "Failed to submit attempt.")
        }
        return null
      } finally {
        if (mountedRef.current) {
          setIsSubmitting(false)
        }
      }
    },
    [attemptId, waitForAllSaves, terminalBlock, mapErrorToTerminalBlock],
  )

  // At timer zero: lock screen and submit what is saved
  useEffect(() => {
    if (
      !session ||
      terminalBlock ||
      submittedResult ||
      remainingMs === null ||
      remainingMs > 0 ||
      autoSubmitTriggeredRef.current
    ) {
      return
    }
    autoSubmitTriggeredRef.current = true
    void submitAttempt({ ignoreFailedSaves: true })
  }, [session, terminalBlock, submittedResult, remainingMs, submitAttempt])

  const isLocked =
    Boolean(terminalBlock) ||
    Boolean(submittedResult) ||
    isSubmitting ||
    (remainingMs !== null && remainingMs <= 0)

  const value = useMemo<AttemptContextValue>(
    () => ({
      session,
      isLoading,
      loadError,
      terminalBlock,
      answersByQuestion,
      saveStatus,
      saveErrorMessage,
      failedQuestions,
      lastSavedAt,
      remainingMs,
      isLocked,
      isSubmitting,
      submitError,
      submittedResult,
      updateAnswer,
      retryFailedSaves,
      submitAttempt,
      reloadSession,
    }),
    [
      session,
      isLoading,
      loadError,
      terminalBlock,
      answersByQuestion,
      saveStatus,
      saveErrorMessage,
      failedQuestions,
      lastSavedAt,
      remainingMs,
      isLocked,
      isSubmitting,
      submitError,
      submittedResult,
      updateAnswer,
      retryFailedSaves,
      submitAttempt,
      reloadSession,
    ],
  )

  return (
    <AttemptContext.Provider value={value}>{children}</AttemptContext.Provider>
  )
}

export function useAttemptContext(): AttemptContextValue {
  const ctx = useContext(AttemptContext)
  if (!ctx) {
    throw new Error("useAttemptContext must be used inside AttemptProvider")
  }
  return ctx
}
