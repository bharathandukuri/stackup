export function summarizeQuestionPrompt(
  markdown: string,
  maxLength?: number,
): string {
  const plain = markdown
    .replace(/!\[[^\]]*\]\([^)]*\)/g, " [Image] ")
    .replace(/<img\b[^>]*>/gi, " [Image] ")
    .replace(/```[\s\S]*?```/g, " [Code] ")
    .replace(/`([^`]*)`/g, "$1")
    .replace(/<[^>]+>/g, " ")
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/[*_~>]+/g, "")
    .replace(/\s+/g, " ")
    .trim()
  if (!plain) {
    return "Question"
  }
  if (maxLength && plain.length > maxLength) {
    return `${plain.slice(0, maxLength)}…`
  }
  return plain
}
