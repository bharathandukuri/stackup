// @vitest-environment node
import { describe, expect, it } from "vitest"

describe("Shiki code highlighting bundle", () => {
  it("tokenizes bundled TypeScript snippets with theme colors", async () => {
    const shiki = await import("shiki/bundle/web")
    expect("ts" in shiki.bundledLanguages).toBe(true)

    const result = await shiki.codeToTokens("const answer: number = 42", {
      lang: "ts",
      theme: "github-light",
    })

    const coloredTokens = result.tokens.flat().filter((token) => Boolean(token.color))
    expect(coloredTokens.length).toBeGreaterThan(0)
  })
})
