export function webAddress(raw) {
  const input = raw.trim()
  if (!input) return ''
  const hasScheme = /^https?:\/\//i.test(input)
  const address = hasScheme ? input : 'https://' + input
  const authority = input.replace(/^https?:\/\//i, '').split(/[/?#]/, 1)[0]
  if (!authority || authority.endsWith(':') || authority.includes('@') || /[\s\\]/.test(input)) return null
  if (!hasScheme && !authority.includes('.')) return null
  try {
    const url = new URL(address)
    const labels = url.hostname.replace(/\.$/, '').split('.')
    if (!url.hostname.startsWith('[') && labels.some(label => !/^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?$/i.test(label))) return null
    return address
  } catch {
    return null
  }
}
