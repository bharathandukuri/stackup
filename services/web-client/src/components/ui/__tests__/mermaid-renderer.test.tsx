import { act, cleanup, render, screen, waitFor } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import {
  MermaidRenderer,
  stripSecurityLevelDirective,
} from "../mermaid-renderer"

const initializeMock = vi.fn()
const renderMock = vi.fn()

vi.mock("mermaid", () => ({
  default: {
    initialize: (...args: unknown[]) => initializeMock(...args),
    render: (...args: unknown[]) => renderMock(...args),
  },
}))

describe("MermaidRenderer", () => {
  beforeEach(() => {
    initializeMock.mockClear()
    renderMock.mockClear()
    document.documentElement.classList.remove("dark")
  })

  afterEach(() => {
    cleanup()
  })

  it("forces securityLevel strict and strips securityLevel overrides from init directives", async () => {
    const maliciousInit = [
      '%%{init: {"securityLevel": "loose", "theme": "forest"}}%%',
      "flowchart TD",
      '  A["<script>alert(1)</script><img src=x onerror=alert(1)>"] --> B[Done]',
      '  click A "javascript:alert(1)"',
    ].join("\n")

    const stripped = stripSecurityLevelDirective(maliciousInit)
    expect(stripped).not.toMatch(/securityLevel/i)
    expect(stripped).toContain('"theme": "forest"')

    renderMock.mockResolvedValue({
      svg: '<svg data-testid="rendered-svg"><g><text>Done</text></g></svg>',
    })

    render(<MermaidRenderer code={maliciousInit} />)

    await waitFor(() => {
      expect(renderMock).toHaveBeenCalledTimes(1)
    })

    expect(initializeMock).toHaveBeenCalledWith(
      expect.objectContaining({
        securityLevel: "strict",
        suppressErrorRendering: true,
      }),
    )

    const passedCode = renderMock.mock.calls[0]?.[1] as string
    expect(passedCode).not.toMatch(/securityLevel/i)
    expect(screen.getByTestId("rendered-svg")).toBeTruthy()
  })

  it("displays an error alert and the original diagram source on invalid syntax without throwing", async () => {
    const badCode = "flowchart TD\n  A -->"
    renderMock.mockRejectedValue(new Error("Parse error on line 2:\nUnexpected EOF"))

    render(<MermaidRenderer code={badCode} />)

    const alert = await screen.findByRole("alert")
    expect(alert.textContent).toContain("Diagram syntax error")
    expect(alert.textContent).toContain("Parse error on line 2")

    const sourceBlock = alert.querySelector('[data-slot="mermaid-error-source"]')
    expect(sourceBlock?.textContent).toContain("flowchart TD")
    expect(sourceBlock?.textContent).toContain("A -->")
  })

  it("follows light and dark themes automatically", async () => {
    renderMock.mockResolvedValue({
      svg: "<svg><text>Theme test</text></svg>",
    })

    render(<MermaidRenderer code={"flowchart LR\n  A --> B"} debounceMs={0} />)

    await waitFor(() => {
      expect(initializeMock).toHaveBeenCalledTimes(1)
    })
    expect(initializeMock.mock.calls[0]?.[0]?.themeVariables?.background).toBe(
      "#ffffff",
    )

    await act(async () => {
      document.documentElement.classList.add("dark")
    })

    await waitFor(
      () => {
        expect(initializeMock).toHaveBeenCalledTimes(2)
      },
      { timeout: 3000 },
    )
    expect(initializeMock.mock.calls[1]?.[0]?.themeVariables?.background).toBe(
      "#161a1f",
    )
  })
})
