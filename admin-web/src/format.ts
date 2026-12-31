export function dateText(date: string | null, includeTime = false) {
  if (!date) return 'Chưa đăng nhập'
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: 'Asia/Ho_Chi_Minh', dateStyle: 'short', timeStyle: includeTime ? 'short' : undefined,
  }).format(new Date(date))
}
