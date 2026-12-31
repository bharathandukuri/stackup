import { lazy, type ComponentType } from "react"
import type { McqQuestionViewProps } from "@/components/questions/mcq-question-view"
import type {
  McqAnswerPayload,
  QuestionType,
} from "@/features/attempts/types/attempt"

const LazyMcqQuestionView = lazy(async () => {
  const mod = await import("@/components/questions/mcq-question-view")
  return { default: mod.McqQuestionView }
})

export interface QuestionRegistryEntry {
  Component: ComponentType<McqQuestionViewProps>
  isAnswered: (payload: McqAnswerPayload | undefined) => boolean
}

export const QUESTION_REGISTRY: Record<QuestionType, QuestionRegistryEntry> = {
  MCQ: {
    Component: LazyMcqQuestionView,
    isAnswered: (payload) => (payload?.selectedOptionIds?.length ?? 0) > 0,
  },
}

export function isQuestionAnswered(
  type: QuestionType,
  payload: McqAnswerPayload | undefined,
): boolean {
  return QUESTION_REGISTRY[type]?.isAnswered(payload) ?? false
}
