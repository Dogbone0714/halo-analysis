import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

export const number = (n: number) => Math.round(n).toLocaleString('zh-TW')
export const percent = (n: number) => `${Math.round(n * 100)}%`
export const duration = (s: number) => {
  const n = Math.round(s)
  return n < 60 ? `${n} 秒` : `${Math.floor(n / 60)} 分 ${n % 60} 秒`
}
export const shortDate = (d: string) =>
  d.length === 2 ? `${d}:00` : `${Number(d.slice(5, 7))}/${Number(d.slice(8, 10))}`
export const date = (iso?: string) =>
  iso ? new Date(iso).toLocaleDateString('zh-TW', { timeZone: 'Asia/Taipei' }) : '—'
export const dateTime = (ms: number) =>
  new Date(ms).toLocaleString('zh-TW', {
    timeZone: 'Asia/Taipei', month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false,
  })

const regions = new Intl.DisplayNames(['zh-TW'], { type: 'region' })
export const country = (code: string) => {
  if (code === 'T1') return 'Tor'
  try {
    return code === 'XX' ? '未知' : (regions.of(code) ?? code)
  } catch {
    return code
  }
}

/** 取整齊的座標軸刻度，最大值為 0 時仍保留一格。 */
export function ticks(max: number, count = 4): number[] {
  const raw = Math.max(1, max) / count
  const base = 10 ** Math.floor(Math.log10(raw))
  const step = Math.max(1, [1, 2, 5, 10].map((m) => m * base).find((s) => s >= raw) ?? raw)
  const result = [0]
  while (result[result.length - 1]! < max || result.length < 2) result.push(result.length * step)
  return result
}

/** 元素寬度，讓圖表依容器大小重畫而不是縮放文字。 */
export function useWidth(el: Ref<HTMLElement | undefined>) {
  const width = ref(600)
  let observer: ResizeObserver | undefined
  onMounted(() => {
    observer = new ResizeObserver(([entry]) => {
      if (entry && entry.contentRect.width > 0) width.value = entry.contentRect.width
    })
    if (el.value) observer.observe(el.value)
  })
  onBeforeUnmount(() => observer?.disconnect())
  return width
}

export function errorText(e: unknown): string {
  const data = (e as { response?: { data?: { detail?: string } } })?.response?.data
  return data?.detail ?? (e instanceof Error ? e.message : '發生未知的錯誤')
}
