import type { Cover } from './model'

declare global {
  interface Window {
    __coolAssets?: Record<string, string>
  }
}
// The optional standalone HTML build embeds the same production assets as data URLs.
export const portable = Boolean(window.__coolAssets)
export function asset(file: string) {
  return window.__coolAssets?.[file] ?? file
}
export const coverArt = (name: Cover) => asset('/covers/' + name + '.svg')
