#!/usr/bin/env node
import { performance } from "node:perf_hooks"

const BASE_URL = (process.env.LOAD_BASE_URL || "http://localhost:18081/api").replace(/\/$/, "")
const MODE = process.argv[2] || "main" // "main" | "ramp"
const CANDIDATE_COUNT = Number(process.env.LOAD_CANDIDATES || "500")
const ADMIN_EMAIL = process.env.LOAD_ADMIN_EMAIL || "admin@stackup.local"
const ADMIN_PASSWORD = process.env.LOAD_ADMIN_PASSWORD || "AdminPass123!"
const CANDIDATE_PASSWORD = process.env.LOAD_CANDIDATE_PASSWORD || "CandidatePass123!"

function percentile(sorted, p) {
  if (sorted.length === 0) return 0
  const idx = Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length))
  return Number(sorted[idx].toFixed(1))
}

class MetricBucket {
  constructor(name) {
    this.name = name
    this.latencies = []
    this.ok = 0
    this.statusCounts = new Map()
    this.codeCounts = new Map()
    this.networkErrors = 0
  }

  record(ms, status, code) {
    this.latencies.push(ms)
    if (status === 0) {
      this.networkErrors++
      return
    }
    this.statusCounts.set(status, (this.statusCounts.get(status) || 0) + 1)
    if (code) {
      this.codeCounts.set(code, (this.codeCounts.get(code) || 0) + 1)
    }
    if (status >= 200 && status < 300) {
      this.ok++
    }
  }

  summary() {
    const sorted = [...this.latencies].sort((a, b) => a - b)
    const total = sorted.length
    const statusObj = Object.fromEntries(this.statusCounts.entries())
    const codeObj = Object.fromEntries(this.codeCounts.entries())
    const err5xx = [...this.statusCounts.entries()]
      .filter(([s]) => s >= 500)
      .reduce((acc, [, c]) => acc + c, 0)
    return {
      name: this.name,
      total,
      ok: this.ok,
      err5xx,
      networkErrors: this.networkErrors,
      minMs: sorted.length ? Number(sorted[0].toFixed(1)) : 0,
      p50Ms: percentile(sorted, 50),
      p95Ms: percentile(sorted, 95),
      p99Ms: percentile(sorted, 99),
      maxMs: sorted.length ? Number(sorted[sorted.length - 1].toFixed(1)) : 0,
      statuses: statusObj,
      codes: codeObj,
    }
  }
}

async function apiRequest(path, { method = "GET", token, body, timeoutMs = 15000 } = {}) {
  const start = performance.now()
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs)
  try {
    const headers = {}
    if (token) headers["Authorization"] = `Bearer ${token}`
    if (body !== undefined) headers["Content-Type"] = "application/json"

    const res = await fetch(`${BASE_URL}${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
      signal: controller.signal,
    })
    const ms = performance.now() - start
    const text = await res.text()
    let data = null
    try {
      data = text ? JSON.parse(text) : null
    } catch {
      data = text
    }
    const code = data && typeof data === "object" ? data.code : undefined
    return { ok: res.ok, status: res.status, code, data, ms, timedOut: false }
  } catch (err) {
    const ms = performance.now() - start
    return {
      ok: false,
      status: 0,
      code: err?.name === "AbortError" ? "TIMEOUT" : "NETWORK_ERROR",
      data: null,
      ms,
      timedOut: true,
    }
  } finally {
    clearTimeout(timer)
  }
}

async function runPool(items, concurrency, fn) {
  const results = new Array(items.length)
  let nextIdx = 0
  async function worker() {
    while (true) {
      const idx = nextIdx++
      if (idx >= items.length) return
      results[idx] = await fn(items[idx], idx)
    }
  }
  const workers = Array.from({ length: Math.min(concurrency, items.length) }, () => worker())
  await Promise.all(workers)
  return results
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

async function authenticateAll() {
  const loginMetric = new MetricBucket("login")
  const adminRes = await apiRequest("/auth/login", {
    method: "POST",
    body: { email: ADMIN_EMAIL, password: ADMIN_PASSWORD },
  })
  if (!adminRes.ok) {
    throw new Error(`Admin login failed: ${adminRes.status} ${JSON.stringify(adminRes.data)}`)
  }
  const adminToken = adminRes.data.accessToken

  const emails = Array.from({ length: CANDIDATE_COUNT }, (_, i) =>
    `load-${String(i + 1).padStart(3, "0")}@stackup.local`,
  )

  const tokens = await runPool(emails, 50, async (email) => {
    const res = await apiRequest("/auth/login", {
      method: "POST",
      body: { email, password: CANDIDATE_PASSWORD },
    })
    loginMetric.record(res.ms, res.status, res.code)
    if (!res.ok) {
      throw new Error(`Candidate login failed for ${email}: ${res.status} ${JSON.stringify(res.data)}`)
    }
    return { email, token: res.data.accessToken }
  })

  return { adminToken, candidates: tokens, loginMetric }
}

async function findAssessmentByTitle(adminToken, title) {
  const res = await apiRequest(`/assessments?search=${encodeURIComponent(title)}&size=20`, {
    token: adminToken,
  })
  if (!res.ok) {
    throw new Error(`Failed to list assessments: ${res.status}`)
  }
  const match = res.data.items.find((a) => a.title === title)
  if (!match) {
    throw new Error(`Assessment not found: ${title}`)
  }
  const detailRes = await apiRequest(`/assessments/${match.id}`, { token: adminToken })
  if (!detailRes.ok) {
    throw new Error(`Failed to get assessment detail: ${detailRes.status}`)
  }
  return detailRes.data
}

function buildExpectedOptionMap(adminAssessmentDetail) {
  // Map questionOrder -> { correctIds: Set<string>, wrongId: string, marks: number, negativeMarks: number }
  const map = new Map()
  for (const q of adminAssessmentDetail.questions) {
    const correctLabels = new Set(q.options.filter((o) => o.correct).map((o) => o.labelMarkdown))
    const wrongLabels = new Set(q.options.filter((o) => !o.correct).map((o) => o.labelMarkdown))
    map.set(q.questionOrder, {
      marks: Number(q.marks),
      negativeMarks: Number(q.negativeMarks),
      correctLabels,
      wrongLabels,
    })
  }
  return map
}

function computeCandidateExpectedScores(sessionPaper, adminQuestionMeta, questionStates) {
  // Each questionState has: confirmed (string[] | null), unknown (string[] | null)
  // Returns Set of valid total score strings (e.g. "2.00")
  let possibleTotals = [0]
  let maxScore = 0

  for (const q of sessionPaper.questions) {
    const meta = adminQuestionMeta.get(q.questionOrder)
    maxScore += meta.marks
    const state = questionStates.get(q.questionSnapshotId) || { confirmed: [], unknown: null }

    const candidateSelections = [state.confirmed]
    if (state.unknown !== null) {
      candidateSelections.push(state.unknown)
    }

    const questionOutcomes = new Set()
    for (const selectedIds of candidateSelections) {
      if (!selectedIds || selectedIds.length === 0) {
        questionOutcomes.add(0)
        continue
      }
      const correctOptionIds = new Set(
        q.options.filter((o) => meta.correctLabels.has(o.labelMarkdown)).map((o) => o.optionSnapshotId),
      )
      const isExact =
        selectedIds.length === correctOptionIds.size &&
        selectedIds.every((id) => correctOptionIds.has(id))
      questionOutcomes.add(isExact ? meta.marks : -meta.negativeMarks)
    }

    const nextTotals = new Set()
    for (const prev of possibleTotals) {
      for (const delta of questionOutcomes) {
        nextTotals.add(Number((prev + delta).toFixed(2)))
      }
    }
    possibleTotals = [...nextTotals]
  }

  return new Set(possibleTotals.map((t) => Math.max(0, t).toFixed(2)))
}

async function fetchAllAdminAttempts(adminToken, assessmentId) {
  const byAttemptId = new Map()
  let page = 0
  while (true) {
    const res = await apiRequest(`/assessments/${assessmentId}/attempts?page=${page}&size=100`, {
      token: adminToken,
    })
    if (!res.ok) {
      throw new Error(`Failed to fetch admin attempts page ${page}: ${res.status}`)
    }
    for (const item of res.data.items) {
      if (item.attemptId) {
        byAttemptId.set(item.attemptId, item)
      }
    }
    if (!res.data.hasNext) break
    page++
  }
  return byAttemptId
}

async function runScenario1SubmitBurst(adminToken, candidates) {
  console.log("\n--- Scenario 1: 500 candidates start, save, and submit within 10s (Quick 7-Minute Aptitude Sprint) ---")
  const detail = await findAssessmentByTitle(adminToken, "Quick 7-Minute Aptitude Sprint")
  const adminMeta = buildExpectedOptionMap(detail)

  const startMetric = new MetricBucket("s1_start")
  const saveMetric = new MetricBucket("s1_save")
  const submitMetric = new MetricBucket("s1_submit")

  const sessions = await runPool(candidates, 50, async (cand, idx) => {
    const res = await apiRequest("/attempts", {
      method: "POST",
      token: cand.token,
      body: { assessmentId: detail.id },
    })
    startMetric.record(res.ms, res.status, res.code)
    if (!res.ok) {
      throw new Error(`S1 start failed for ${cand.email}: ${res.status} ${JSON.stringify(res.data)}`)
    }
    return { cand, idx, session: res.data, states: new Map() }
  })

  // Each candidate saves Q1 (even index -> correct, odd index -> wrong)
  await runPool(sessions, 50, async (entry) => {
    const q1 = entry.session.paper.questions[0]
    const meta = adminMeta.get(q1.questionOrder)
    const targetOption =
      entry.idx % 2 === 0
        ? q1.options.find((o) => meta.correctLabels.has(o.labelMarkdown))
        : q1.options.find((o) => meta.wrongLabels.has(o.labelMarkdown))
    const selectedIds = [targetOption.optionSnapshotId]

    const res = await apiRequest(`/attempts/${entry.session.attemptId}/answers/${q1.questionSnapshotId}`, {
      method: "PUT",
      token: entry.cand.token,
      body: {
        sessionId: entry.session.sessionId,
        clientSeq: 1,
        questionType: "MCQ",
        answerPayload: { selectedOptionIds: selectedIds },
      },
    })
    saveMetric.record(res.ms, res.status, res.code)
    if (!res.ok) {
      throw new Error(`S1 save failed for ${entry.cand.email}: ${res.status} ${JSON.stringify(res.data)}`)
    }
    entry.states.set(q1.questionSnapshotId, { confirmed: selectedIds, unknown: null })
  })

  // Submit all 500 spread across < 8 seconds (well within 10s requirement)
  const submitWallStart = performance.now()
  await runPool(sessions, 100, async (entry) => {
    const staggerMs = (entry.idx % 50) * 80 // 0..4s stagger
    await sleep(staggerMs)
    const res = await apiRequest(`/attempts/${entry.session.attemptId}/submit`, {
      method: "POST",
      token: entry.cand.token,
      body: { sessionId: entry.session.sessionId },
    })
    submitMetric.record(res.ms, res.status, res.code)
    if (!res.ok) {
      throw new Error(`S1 submit failed for ${entry.cand.email}: ${res.status} ${JSON.stringify(res.data)}`)
    }
  })
  const submitWallMs = Number((performance.now() - submitWallStart).toFixed(1))

  // Verify scores
  const dbAttempts = await fetchAllAdminAttempts(adminToken, detail.id)
  let wrongScores = 0
  for (const entry of sessions) {
    const row = dbAttempts.get(entry.session.attemptId)
    const validScores = computeCandidateExpectedScores(entry.session.paper, adminMeta, entry.states)
    const actualScore = row && row.score !== null ? Number(row.score).toFixed(2) : "NULL"
    if (!row || row.status !== "SUBMITTED" || !validScores.has(actualScore)) {
      wrongScores++
    }
  }

  return {
    submitWallMs,
    wrongScores,
    metrics: [startMetric.summary(), saveMetric.summary(), submitMetric.summary()],
  }
}

async function runScenario2RealisticSaveAndStop(adminToken, candidates) {
  console.log("\n--- Scenario 2: 500 candidates realistic save pacing (~1 save/30s) + Admin Stop ---")
  const detail = await findAssessmentByTitle(adminToken, "Live Full-Stack Aptitude")
  const adminMeta = buildExpectedOptionMap(detail)

  const startMetric = new MetricBucket("s2_start")
  const saveMetric = new MetricBucket("s2_save")
  const stopMetric = new MetricBucket("s2_stop")

  const sessions = await runPool(candidates, 50, async (cand, idx) => {
    const res = await apiRequest("/attempts", {
      method: "POST",
      token: cand.token,
      body: { assessmentId: detail.id },
    })
    startMetric.record(res.ms, res.status, res.code)
    if (!res.ok) {
      throw new Error(`S2 start failed for ${cand.email}: ${res.status} ${JSON.stringify(res.data)}`)
    }
    return { cand, idx, session: res.data, states: new Map(), seqByQ: new Map() }
  })

  // Realistic pacing: 1 save per candidate every 30s -> staggered across 30s, running for 36s;
  // admin stops at t = 22s while saves are in flight.
  let keepSaving = true
  let stopTriggered = false
  let stopResult = null
  let unexpectedSaveErrors = 0

  const candidateLoops = sessions.map(async (entry) => {
    const initialDelay = (entry.idx / CANDIDATE_COUNT) * 30_000
    await sleep(initialDelay)
    let round = 0
    while (keepSaving) {
      const q = entry.session.paper.questions[round % entry.session.paper.questions.length]
      const meta = adminMeta.get(q.questionOrder)
      const pickCorrect = (entry.idx + round) % 3 !== 0
      const opt = pickCorrect
        ? q.options.find((o) => meta.correctLabels.has(o.labelMarkdown))
        : q.options.find((o) => meta.wrongLabels.has(o.labelMarkdown))
      const selectedIds = [opt.optionSnapshotId]

      const nextSeq = (entry.seqByQ.get(q.questionSnapshotId) || 0) + 1
      entry.seqByQ.set(q.questionSnapshotId, nextSeq)

      const existingState = entry.states.get(q.questionSnapshotId) || { confirmed: [], unknown: null }

      const res = await apiRequest(`/attempts/${entry.session.attemptId}/answers/${q.questionSnapshotId}`, {
        method: "PUT",
        token: entry.cand.token,
        body: {
          sessionId: entry.session.sessionId,
          clientSeq: nextSeq,
          questionType: "MCQ",
          answerPayload: { selectedOptionIds: selectedIds },
        },
        timeoutMs: 10000,
      })
      saveMetric.record(res.ms, res.status, res.code)

      if (res.ok) {
        entry.states.set(q.questionSnapshotId, { confirmed: selectedIds, unknown: null })
      } else if (res.timedOut || res.status === 0) {
        // Save timed out around stop -> unknown outcome; either prior confirmed or this payload is valid
        entry.states.set(q.questionSnapshotId, {
          confirmed: existingState.confirmed,
          unknown: selectedIds,
        })
      } else if (res.status === 409 && res.code === "ASSESSMENT_STOPPED") {
        // Rejected cleanly after stop; prior confirmed stands
        break
      } else {
        unexpectedSaveErrors++
      }

      round++
      await sleep(30_000)
    }
  })

  // Trigger admin stop at t = 22s while realistic saves are actively arriving
  await sleep(22_000)
  stopTriggered = true
  const stopRes = await apiRequest(`/assessments/${detail.id}/stop`, {
    method: "POST",
    token: adminToken,
    body: { lockVersion: detail.lockVersion },
    timeoutMs: 30_000,
  })
  stopMetric.record(stopRes.ms, stopRes.status, stopRes.code)
  stopResult = stopRes
  if (!stopRes.ok) {
    throw new Error(`Admin stop failed: ${stopRes.status} ${JSON.stringify(stopRes.data)}`)
  }

  // Let post-stop saves hit ASSESSMENT_STOPPED briefly, then exit loops
  await sleep(2000)
  keepSaving = false
  await Promise.all(candidateLoops)

  // Verify post-stop save is rejected
  const postStopSave = await apiRequest(
    `/attempts/${sessions[0].session.attemptId}/answers/${sessions[0].session.paper.questions[0].questionSnapshotId}`,
    {
      method: "PUT",
      token: sessions[0].cand.token,
      body: {
        sessionId: sessions[0].session.sessionId,
        clientSeq: 9999,
        questionType: "MCQ",
        answerPayload: { selectedOptionIds: [] },
      },
    },
  )

  // Verify scores for all 500 candidates
  const dbAttempts = await fetchAllAdminAttempts(adminToken, detail.id)
  let wrongScores = 0
  let unfinalized = 0
  for (const entry of sessions) {
    const row = dbAttempts.get(entry.session.attemptId)
    if (!row || row.status !== "STOPPED") {
      unfinalized++
      continue
    }
    const validScores = computeCandidateExpectedScores(entry.session.paper, adminMeta, entry.states)
    const actualScore = row.score !== null ? Number(row.score).toFixed(2) : "NULL"
    if (!validScores.has(actualScore)) {
      wrongScores++
    }
  }

  return {
    stopTriggered,
    stopDurationMs: Number(stopResult.ms.toFixed(1)),
    stoppedAttemptCount: stopResult.data.stoppedAttemptCount,
    postStopSaveRejectedWithStopped:
      postStopSave.status === 409 && postStopSave.code === "ASSESSMENT_STOPPED",
    unexpectedSaveErrors,
    unfinalized,
    wrongScores,
    metrics: [startMetric.summary(), saveMetric.summary(), stopMetric.summary()],
  }
}

async function runScenario3RampUp(adminToken, candidates) {
  console.log("\n--- Scenario 3: Save Rate Ramp-Up to Find Breaking Point ---")
  const detail = await findAssessmentByTitle(adminToken, "Live Full-Stack Aptitude")
  const adminMeta = buildExpectedOptionMap(detail)

  const sessions = await runPool(candidates, 50, async (cand, idx) => {
    const res = await apiRequest("/attempts", {
      method: "POST",
      token: cand.token,
      body: { assessmentId: detail.id },
    })
    if (!res.ok) {
      throw new Error(`Ramp start failed: ${res.status}`)
    }
    return { cand, idx, session: res.data, seq: 1 }
  })

  const targetRatesPerSec = [50, 150, 300, 600, 1000]
  const stepResults = []

  for (const targetRps of targetRatesPerSec) {
    const metric = new MetricBucket(`ramp_${targetRps}_rps`)
    const durationSec = 5
    const totalRequests = targetRps * durationSec
    const intervalMs = 1000 / targetRps

    const batchStart = performance.now()
    const inFlight = []
    for (let i = 0; i < totalRequests; i++) {
      const targetAt = batchStart + i * intervalMs
      const delay = targetAt - performance.now()
      if (delay > 1) {
        await sleep(delay)
      }
      const entry = sessions[i % sessions.length]
      const q = entry.session.paper.questions[0]
      const meta = adminMeta.get(q.questionOrder)
      const opt = q.options.find((o) => meta.correctLabels.has(o.labelMarkdown))
      const seq = entry.seq++

      inFlight.push(
        apiRequest(`/attempts/${entry.session.attemptId}/answers/${q.questionSnapshotId}`, {
          method: "PUT",
          token: entry.cand.token,
          body: {
            sessionId: entry.session.sessionId,
            clientSeq: seq,
            questionType: "MCQ",
            answerPayload: { selectedOptionIds: [opt.optionSnapshotId] },
          },
          timeoutMs: 10000,
        }).then((res) => {
          metric.record(res.ms, res.status, res.code)
        }),
      )
    }
    await Promise.all(inFlight)
    const wallSec = (performance.now() - batchStart) / 1000
    const s = metric.summary()
    s.actualRps = Number((s.total / wallSec).toFixed(1))
    stepResults.push(s)
    console.log(
      `Ramp ${targetRps} req/s -> actual ${s.actualRps} req/s | p50=${s.p50Ms}ms p95=${s.p95Ms}ms p99=${s.p99Ms}ms max=${s.maxMs}ms | 5xx=${s.err5xx} netErr=${s.networkErrors} statuses=${JSON.stringify(s.statuses)}`,
    )
    if (s.p95Ms > 300 || s.err5xx > 0 || s.networkErrors > 0) {
      break
    }
  }

  return stepResults
}

async function main() {
  const { adminToken, candidates, loginMetric } = await authenticateAll()
  if (MODE === "main") {
    const s1 = await runScenario1SubmitBurst(adminToken, candidates)
    const s2 = await runScenario2RealisticSaveAndStop(adminToken, candidates)
    console.log("\n=== MAIN LOAD TEST REPORT ===")
    console.log(
      JSON.stringify(
        {
          login: loginMetric.summary(),
          scenario1_submit_burst: s1,
          scenario2_realistic_save_and_stop: s2,
        },
        null,
        2,
      ),
    )
  } else if (MODE === "ramp") {
    const ramp = await runScenario3RampUp(adminToken, candidates)
    console.log("\n=== RAMP-UP LOAD TEST REPORT ===")
    console.log(JSON.stringify({ login: loginMetric.summary(), ramp }, null, 2))
  } else {
    throw new Error(`Unknown mode: ${MODE}`)
  }
}

main().catch((err) => {
  console.error(err)
  process.exit(1)
})
