// Inline stroke icons (no icon library needed).
const S = ({ children, size = 20, fill = 'none', ...p }) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill={fill} stroke={fill === 'none' ? 'currentColor' : 'none'} strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" {...p}>
    {children}
  </svg>
)

export const IconChat = (p) => <S {...p}><path d="M21 12a8 8 0 0 1-11.6 7.1L4 20l1-4.6A8 8 0 1 1 21 12z" /></S>
export const IconTemplate = (p) => <S {...p}><rect x="4" y="3" width="16" height="18" rx="2" /><path d="M8 8h8M8 12h8M8 16h5" /></S>
export const IconContacts = (p) => <S {...p}><circle cx="9" cy="8" r="4" /><path d="M2 21c0-4 3-6 7-6s7 2 7 6M17 4a4 4 0 0 1 0 8M22 21c0-3-2-5-4-5.6" /></S>
export const IconTeam = (p) => <S {...p}><rect x="3" y="4" width="18" height="16" rx="2" /><path d="M3 9h18M8 4v16" /></S>
export const IconLogout = (p) => <S {...p}><path d="M15 4h4v16h-4M10 8l-4 4 4 4M6 12h10" /></S>
export const IconPlus = (p) => <S {...p}><path d="M12 5v14M5 12h14" /></S>
export const IconSearch = (p) => <S {...p}><circle cx="11" cy="11" r="7" /><path d="M21 21l-4.3-4.3" /></S>
export const IconClock = (p) => <S {...p}><circle cx="12" cy="12" r="9" /><path d="M12 7v5l3 2" /></S>
export const IconChevron = (p) => <S {...p}><path d="M6 9l6 6 6-6" /></S>
export const IconBack = (p) => <S {...p}><path d="M15 5l-7 7 7 7" /></S>
export const IconAttach = (p) => <S {...p}><path d="M21 11l-8.5 8.5a5 5 0 0 1-7-7L14 4a3.5 3.5 0 0 1 5 5l-8.5 8.5a2 2 0 0 1-3-3L15 7" /></S>
export const IconMic = (p) => <S {...p}><rect x="9" y="3" width="6" height="12" rx="3" /><path d="M5 11a7 7 0 0 0 14 0M12 18v3" /></S>
export const IconSend = (p) => <S fill="currentColor" {...p}><path d="M3 20l18-8L3 4v6l12 2-12 2z" /></S>
export const IconDownload = (p) => <S {...p}><path d="M12 4v12M6 11l6 6 6-6M5 20h14" /></S>
export const IconNote = (p) => <S {...p}><path d="M4 4h12l4 4v12H4z" /><path d="M8 12h8M8 16h5" /></S>
export const IconX = (p) => <S {...p}><path d="M6 6l12 12M18 6L6 18" /></S>
export const IconPin = (p) => <S {...p}><path d="M12 21s-7-6-7-11a7 7 0 0 1 14 0c0 5-7 11-7 11z" /><circle cx="12" cy="10" r="2.5" /></S>
export const IconRefresh = (p) => <S {...p}><path d="M20 11a8 8 0 0 0-14.7-4.3L4 8M4 4v4h4M4 13a8 8 0 0 0 14.7 4.3L20 16M20 20v-4h-4" /></S>

export function Ticks({ status }) {
  if (status === 'pending') return <S size={14} style={{ color: '#8696A0' }}><circle cx="12" cy="12" r="8" /><path d="M12 8v4l2 2" /></S>
  if (status === 'failed') return <span className="tick-failed" title="Failed">!</span>
  const color = status === 'read' ? '#53BDEB' : '#8696A0'
  const double = status === 'delivered' || status === 'read'
  return (
    <svg width="16" height="11" viewBox="0 0 16 11" fill="none" stroke={color} strokeWidth="1.6" role="img" aria-label={status}>
      {double ? <path d="M1 6l3 3 6-7M6 9l1 1 7-8" /> : <path d="M3 6l3 3 6-7" />}
    </svg>
  )
}
