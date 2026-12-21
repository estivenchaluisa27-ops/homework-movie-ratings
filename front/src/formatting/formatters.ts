import type { ScreeningFormat } from '../api/views.ts'

const locale = 'es-EC'
const cinemaTimeZone = 'America/Guayaquil'
const millisecondsPerDay = 24 * 60 * 60 * 1000

const timeFormatter = new Intl.DateTimeFormat(locale, {
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
  timeZone: cinemaTimeZone,
})
const timeWithSecondsFormatter = new Intl.DateTimeFormat(locale, {
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hourCycle: 'h23',
  timeZone: cinemaTimeZone,
})
const dayFormatter = new Intl.DateTimeFormat(locale, {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  timeZone: cinemaTimeZone,
})
const isoDateFormatter = new Intl.DateTimeFormat('en-CA', {
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  timeZone: cinemaTimeZone,
})
const usdFormatter = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' })
const averageFormatter = new Intl.NumberFormat(locale, { minimumFractionDigits: 1, maximumFractionDigits: 1 })

export const screeningFormatLabels: Record<ScreeningFormat, string> = {
  STANDARD: '2D',
  THREE_DIMENSIONAL: '3D',
  IMAX: 'IMAX',
  VIP: 'VIP',
}

export function formatTime(instant: string): string {
  return timeFormatter.format(new Date(instant))
}

export function formatTimeWithSeconds(instant: string): string {
  return timeWithSecondsFormatter.format(new Date(instant))
}

export function formatDayAndTime(instant: string): string {
  return `${dayFormatter.format(new Date(instant))}, ${formatTime(instant)}`
}

export function isInThePast(instant: string): boolean {
  return Date.parse(instant) <= Date.now()
}

export function formatUsd(amount: number): string {
  return usdFormatter.format(amount)
}

export function formatAverage(average: number): string {
  return averageFormatter.format(average)
}

export interface SelectableDate {
  isoDate: string
  label: string
}

export function listSelectableDates(dayCount: number): SelectableDate[] {
  return Array.from({ length: dayCount }, (_, dayOffset) => {
    const day = new Date(Date.now() + dayOffset * millisecondsPerDay)
    return {
      isoDate: isoDateFormatter.format(day),
      label: dayOffset === 0 ? 'Hoy' : dayFormatter.format(day),
    }
  })
}
