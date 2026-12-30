import { useMemo, useState } from "react"
import {
  AlertCircleIcon,
  CalendarIcon,
  ClockIcon,
  GlobeIcon,
  XIcon,
} from "lucide-react"
import { cn } from "cn"
import { Button } from "@/components/ui/button"
import { Calendar } from "@/components/ui/calendar"
import { Field, FieldError, FieldLabel } from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from "@/components/ui/popover"
import {
  dateStringToLocalDate,
  formatInTimeZone,
  isoToZonedParts,
  localDateToDateString,
  zonedDateTimeToIso,
} from "@/features/assessments/utils/assessment-schedule"

export interface AssessmentScheduleFieldsProps {
  startsAt: string | null
  endsAt: string | null
  durationMinutes: number
  timeZone: string
  errorMessage?: string
  disabled?: boolean
  onChange: (next: { startsAt: string | null; endsAt: string | null }) => void
}

interface BoundPickerProps {
  id: string
  label: string
  defaultTime: string
  value: string | null
  timeZone: string
  disabled?: boolean
  onChange: (nextIso: string | null) => void
}

function BoundDateTimePicker({
  id,
  label,
  defaultTime,
  value,
  timeZone,
  disabled,
  onChange,
}: BoundPickerProps) {
  const [calendarOpen, setCalendarOpen] = useState(false)
  const parts = useMemo(() => isoToZonedParts(value, timeZone), [value, timeZone])
  const selectedDay = useMemo(
    () => dateStringToLocalDate(parts?.date),
    [parts?.date],
  )

  const handleDaySelect = (day: Date | undefined) => {
    const nextDate = localDateToDateString(day)
    if (!nextDate) {
      return
    }
    const nextIso = zonedDateTimeToIso(
      nextDate,
      parts?.time ?? defaultTime,
      timeZone,
    )
    if (nextIso) {
      onChange(nextIso)
    }
    setCalendarOpen(false)
  }

  const handleTimeChange = (nextTime: string) => {
    if (!nextTime) {
      return
    }
    const fallbackDate =
      parts?.date ??
      isoToZonedParts(new Date().toISOString(), timeZone)?.date ??
      localDateToDateString(new Date())
    if (!fallbackDate) {
      return
    }
    const nextIso = zonedDateTimeToIso(fallbackDate, nextTime, timeZone)
    if (nextIso) {
      onChange(nextIso)
    }
  }

  return (
    <Field>
      <div className="flex items-center justify-between gap-2">
        <FieldLabel htmlFor={`${id}-time`}>{label}</FieldLabel>
        {value && !disabled && (
          <Button
            type="button"
            variant="ghost"
            size="xs"
            className="h-6 gap-1 rounded-lg px-1.5 text-muted-foreground"
            onClick={() => onChange(null)}
          >
            <XIcon className="size-3" />
            Clear
          </Button>
        )}
      </div>

      <div className="flex flex-wrap items-center gap-2">
        <Popover open={calendarOpen} onOpenChange={setCalendarOpen}>
          <PopoverTrigger
            render={
              <Button
                id={`${id}-date`}
                type="button"
                variant="outline"
                disabled={disabled}
                aria-label={`${label} date`}
                className={cn(
                  "h-9 flex-1 justify-start gap-2 rounded-xl font-normal",
                  !parts && "text-muted-foreground",
                )}
              />
            }
          >
            <CalendarIcon className="size-4 text-muted-foreground" />
            <span className="truncate">
              {parts ? parts.date : "Pick a date"}
            </span>
          </PopoverTrigger>
          <PopoverContent align="start" className="w-auto p-2">
            <Calendar
              mode="single"
              selected={selectedDay}
              onSelect={handleDaySelect}
              defaultMonth={selectedDay}
            />
          </PopoverContent>
        </Popover>

        <div className="relative w-36 shrink-0">
          <ClockIcon className="pointer-events-none absolute top-1/2 left-2.5 size-3.5 -translate-y-1/2 text-muted-foreground" />
          <Input
            id={`${id}-time`}
            type="time"
            aria-label={`${label} time`}
            disabled={disabled}
            value={parts?.time ?? ""}
            onChange={(event) => handleTimeChange(event.target.value)}
            className="h-9 rounded-xl pl-8 tabular-nums"
          />
        </div>
      </div>

      <p className="text-[11px] text-muted-foreground">
        {value ? formatInTimeZone(value, timeZone) : "Not scheduled"}
      </p>
    </Field>
  )
}

export function AssessmentScheduleFields({
  startsAt,
  endsAt,
  durationMinutes,
  timeZone,
  errorMessage,
  disabled,
  onChange,
}: AssessmentScheduleFieldsProps) {
  const windowSummary = useMemo(() => {
    if (!startsAt || !endsAt) {
      return {
        tone: "muted" as const,
        text: "Schedule dates are optional in draft, but both start and end times are required before publishing.",
      }
    }
    const startMs = Date.parse(startsAt)
    const endMs = Date.parse(endsAt)
    if (!Number.isFinite(startMs) || !Number.isFinite(endMs)) {
      return null
    }
    if (startMs >= endMs) {
      return {
        tone: "error" as const,
        text: "End time must be after start time.",
      }
    }
    const windowMinutes = Math.floor((endMs - startMs) / 60_000)
    if (windowMinutes < durationMinutes) {
      return {
        tone: "error" as const,
        text: `Window is ${windowMinutes} min, which is shorter than the ${durationMinutes} min duration.`,
      }
    }
    return {
      tone: "ok" as const,
      text: `Window: ${windowMinutes} min (fits ${durationMinutes} min duration).`,
    }
  }, [durationMinutes, endsAt, startsAt])

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-border/70 bg-muted/25 px-3 py-2 text-xs text-muted-foreground">
        <span className="inline-flex items-center gap-1.5 font-medium text-foreground">
          <GlobeIcon className="size-3.5 text-primary" />
          Browser time zone: {timeZone}
        </span>
        {(startsAt || endsAt) && !disabled && (
          <Button
            type="button"
            variant="ghost"
            size="xs"
            className="h-6 rounded-lg text-muted-foreground"
            onClick={() => onChange({ startsAt: null, endsAt: null })}
          >
            Clear schedule
          </Button>
        )}
      </div>

      <div className="grid gap-4 sm:grid-cols-2">
        <BoundDateTimePicker
          id="assessment-starts-at"
          label="Start time"
          defaultTime="09:00"
          value={startsAt}
          timeZone={timeZone}
          disabled={disabled}
          onChange={(nextStart) => onChange({ startsAt: nextStart, endsAt })}
        />
        <BoundDateTimePicker
          id="assessment-ends-at"
          label="End time"
          defaultTime="11:00"
          value={endsAt}
          timeZone={timeZone}
          disabled={disabled}
          onChange={(nextEnd) => onChange({ startsAt, endsAt: nextEnd })}
        />
      </div>

      {errorMessage ? (
        <FieldError errors={[{ message: errorMessage }]} />
      ) : (
        windowSummary && (
          <p
            className={cn(
              "flex items-center gap-1.5 text-xs",
              windowSummary.tone === "error"
                ? "font-medium text-destructive"
                : "text-muted-foreground",
            )}
          >
            {windowSummary.tone === "error" && (
              <AlertCircleIcon className="size-3.5 shrink-0" />
            )}
            {windowSummary.text}
          </p>
        )
      )}
    </div>
  )
}
