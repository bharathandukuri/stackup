import { describe, expect, it, vi } from "vitest"
import { AxiosError, AxiosHeaders } from "axios"

vi.mock("@/lib/api-client", () => ({
  default: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

import {
  archiveAssessmentApi,
  createAssessmentApi,
  deleteAssessmentApi,
  getAssessmentApi,
  listAssessmentsApi,
  publishAssessmentApi,
  releaseResultsNowApi,
  replaceAssessmentQuestionsApi,
  unpublishAssessmentApi,
  updateAssessmentApi,
} from "@/features/assessments/api/assessments-api"
import { API_ERROR_CODES, parseApiError } from "@/lib/api-error"
import apiClient from "@/lib/api-client"

describe("assessments-api", () => {
  it("lists assessments with normalized query parameters", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({
      data: { items: [], page: 0, size: 10 },
    })

    await listAssessmentsApi({
      page: 0,
      size: 20,
      search: "  Aptitude  ",
      status: "PUBLISHED",
      windowState: "UPCOMING",
      sortBy: "startsAt",
      sortDir: "asc",
    })

    expect(apiClient.get).toHaveBeenCalledWith("/assessments", {
      params: {
        page: 0,
        size: 20,
        search: "Aptitude",
        status: "PUBLISHED",
        windowState: "UPCOMING",
        sortBy: "startsAt",
        sortDir: "asc",
      },
    })
  })

  it("calls get, create, update, replaceQuestions, lifecycle actions, and delete endpoints", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({ data: { id: "a-1" } })
    await getAssessmentApi("a-1")
    expect(apiClient.get).toHaveBeenCalledWith("/assessments/a-1")

    vi.mocked(apiClient.post).mockResolvedValueOnce({ data: { id: "a-1" } })
    await createAssessmentApi({
      title: "Midterm",
      description: null,
      instructionsMarkdown: "Read carefully",
      durationMinutes: 45,
    })
    expect(apiClient.post).toHaveBeenCalledWith("/assessments", {
      title: "Midterm",
      description: null,
      instructionsMarkdown: "Read carefully",
      durationMinutes: 45,
      startsAt: null,
      endsAt: null,
      resultReleasePolicy: "AFTER_WINDOW_ENDS",
      resultsReleaseAt: null,
    })

    vi.mocked(apiClient.put).mockResolvedValueOnce({ data: { id: "a-1" } })
    await updateAssessmentApi("a-1", {
      title: "Midterm v2",
      durationMinutes: 60,
      resultReleasePolicy: "IMMEDIATELY_ON_SUBMIT",
      lockVersion: 2,
    })
    expect(apiClient.put).toHaveBeenCalledWith("/assessments/a-1", {
      title: "Midterm v2",
      description: null,
      instructionsMarkdown: null,
      durationMinutes: 60,
      startsAt: null,
      endsAt: null,
      resultReleasePolicy: "IMMEDIATELY_ON_SUBMIT",
      resultsReleaseAt: null,
      lockVersion: 2,
    })

    vi.mocked(apiClient.put).mockResolvedValueOnce({ data: { id: "a-1" } })
    await replaceAssessmentQuestionsApi("a-1", {
      lockVersion: 3,
      questions: [{ mcqId: "m-1", marks: 2, negativeMarks: 0.5 }],
    })
    expect(apiClient.put).toHaveBeenCalledWith("/assessments/a-1/questions", {
      lockVersion: 3,
      questions: [{ mcqId: "m-1", marks: 2, negativeMarks: 0.5 }],
    })

    vi.mocked(apiClient.post).mockResolvedValue({ data: { id: "a-1" } })
    await publishAssessmentApi("a-1", { lockVersion: 4 })
    expect(apiClient.post).toHaveBeenCalledWith("/assessments/a-1/publish", {
      lockVersion: 4,
    })

    await unpublishAssessmentApi("a-1", { lockVersion: 5 })
    expect(apiClient.post).toHaveBeenCalledWith("/assessments/a-1/unpublish", {
      lockVersion: 5,
    })

    await archiveAssessmentApi("a-1", { lockVersion: 6 })
    expect(apiClient.post).toHaveBeenCalledWith("/assessments/a-1/archive", {
      lockVersion: 6,
    })

    await releaseResultsNowApi("a-1", { lockVersion: 7 })
    expect(apiClient.post).toHaveBeenCalledWith(
      "/assessments/a-1/release-results",
      {
        lockVersion: 7,
      },
    )

    vi.mocked(apiClient.delete).mockResolvedValueOnce({})
    await deleteAssessmentApi("a-1")
    expect(apiClient.delete).toHaveBeenCalledWith("/assessments/a-1")
  })
})

describe("api-error assessment codes", () => {
  it("provides fallback messages for new assessment and updated MCQ codes", () => {
    const codes = [
      API_ERROR_CODES.MCQ_IN_USE,
      API_ERROR_CODES.MCQ_NOT_PUBLISHED,
      API_ERROR_CODES.ASSESSMENT_NOT_EDITABLE,
      API_ERROR_CODES.ASSESSMENT_INVALID_STATE,
      API_ERROR_CODES.ASSESSMENT_IN_USE,
    ]

    for (const code of codes) {
      const err = new AxiosError(
        "Request failed",
        "ERR_BAD_REQUEST",
        undefined,
        undefined,
        {
          status: 409,
          statusText: "Conflict",
          headers: new AxiosHeaders(),
          config: { headers: new AxiosHeaders() },
          data: {
            status: 409,
            error: "Conflict",
            code,
            message: "",
            path: "/assessments",
            timestamp: new Date().toISOString(),
          },
        },
      )

      const parsed = parseApiError(err)
      expect(parsed.code).toBe(code)
      expect(parsed.message).not.toBe("Request failed. Please try again.")
      expect(parsed.message.length).toBeGreaterThan(10)
    }
  })
})
