import type { ReactNode } from "react";

type IconProps = { className?: string };

function Icon({ className = "h-5 w-5", children }: IconProps & { children: ReactNode }) {
  return (
    <svg
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.75}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden="true"
    >
      {children}
    </svg>
  );
}

export function IconTicket({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M3 9V7a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2v2a3 3 0 0 0 0 6v2a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-2a3 3 0 0 0 0-6Z" />
      <path d="M13 6v12" strokeDasharray="2 2.5" />
    </Icon>
  );
}

export function IconUser({ className }: IconProps) {
  return (
    <Icon className={className}>
      <circle cx="12" cy="8" r="3.5" />
      <path d="M5 20c1.2-3.4 3.9-5 7-5s5.8 1.6 7 5" />
    </Icon>
  );
}

export function IconLogout({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
      <path d="m16 17 5-5-5-5M21 12H9" />
    </Icon>
  );
}

export function IconEye({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7Z" />
      <circle cx="12" cy="12" r="3" />
    </Icon>
  );
}

export function IconEyeOff({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="m3 3 18 18" />
      <path d="M10.6 5.1A9.8 9.8 0 0 1 12 5c6.5 0 10 7 10 7a17.2 17.2 0 0 1-2.9 3.7M6.6 6.9A16.9 16.9 0 0 0 2 12s3.5 7 10 7a9.7 9.7 0 0 0 5.4-1.6" />
      <path d="M9.9 9.9a3 3 0 0 0 4.2 4.2" />
    </Icon>
  );
}

export function IconArrowRight({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M4 12h16m0 0-6-6m6 6-6 6" />
    </Icon>
  );
}

export function IconStorefront({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M4 10v10h16V10M3 10l2-6h14l2 6M3 10a3 3 0 0 0 6 0 3 3 0 0 0 6 0 3 3 0 0 0 6 0M9 20v-6h6v6" />
    </Icon>
  );
}

export function IconSearch({ className }: IconProps) {
  return (
    <Icon className={className}>
      <circle cx="11" cy="11" r="6.5" />
      <path d="m16 16 4.5 4.5" />
    </Icon>
  );
}

export function IconCalendar({ className }: IconProps) {
  return (
    <Icon className={className}>
      <rect x="3.5" y="5" width="17" height="15" rx="2.5" />
      <path d="M8 3.5v3M16 3.5v3M3.5 10h17" />
    </Icon>
  );
}

export function IconUsers({ className }: IconProps) {
  return (
    <Icon className={className}>
      <circle cx="9" cy="8" r="3.25" />
      <path d="M3.5 19.5c.6-3.2 2.7-5 5.5-5s4.9 1.8 5.5 5" />
      <path d="M16 5.2a3 3 0 0 1 0 5.6M17.5 14.9c1.7.6 2.8 2.2 3.1 4.6" />
    </Icon>
  );
}

export function IconMapPin({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M12 21s6.5-5.4 6.5-10.5a6.5 6.5 0 1 0-13 0C5.5 15.6 12 21 12 21Z" />
      <circle cx="12" cy="10.3" r="2.4" />
    </Icon>
  );
}

export function IconCheck({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="m4.5 12.5 5 5 10-11" />
    </Icon>
  );
}

export function IconStar({ className = "h-4 w-4" }: IconProps) {
  return (
    <svg viewBox="0 0 24 24" fill="currentColor" className={className} aria-hidden="true">
      <path d="m12 2.8 2.8 5.9 6.4.9-4.7 4.5 1.2 6.4-5.7-3.1-5.7 3.1 1.2-6.4L2.8 9.6l6.4-.9L12 2.8Z" />
    </svg>
  );
}

export function IconShield({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M12 3 4.8 5.8v5.4c0 4.3 2.9 7.5 7.2 9.3 4.3-1.8 7.2-5 7.2-9.3V5.8L12 3Z" />
      <path d="m8.7 11.7 2.2 2.2 4.5-4.6" />
    </Icon>
  );
}

export function IconCompass({ className }: IconProps) {
  return (
    <Icon className={className}>
      <circle cx="12" cy="12" r="9" />
      <path d="m15.8 8.2-2.1 5.5-5.5 2.1 2.1-5.5 5.5-2.1Z" />
    </Icon>
  );
}

export function IconSparkles({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M12 3.5 13.5 8 18 9.5 13.5 11 12 15.5 10.5 11 6 9.5 10.5 8 12 3.5Z" />
      <path d="m18.5 15 .7 2.3 2.3.7-2.3.7-.7 2.3-.7-2.3-2.3-.7 2.3-.7.7-2.3Z" />
    </Icon>
  );
}

export function IconPhone({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M7.2 3.8 9.5 8 7.7 9.8c1 2.1 2.4 3.5 4.5 4.5l1.8-1.8 4.2 2.3-.7 3.2c-.2.9-1 1.5-1.9 1.4C9.2 18.6 5.4 14.8 4.6 8.4c-.1-.9.5-1.7 1.4-1.9l1.2-.3Z" />
    </Icon>
  );
}

export function IconMail({ className }: IconProps) {
  return (
    <Icon className={className}>
      <rect x="3" y="5" width="18" height="14" rx="2.5" />
      <path d="m4 7 8 6 8-6" />
    </Icon>
  );
}

export function IconClock({ className }: IconProps) {
  return (
    <Icon className={className}>
      <circle cx="12" cy="12" r="8.5" />
      <path d="M12 7.5V12l3 2" />
    </Icon>
  );
}

export function IconChevronLeft({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="m14.5 5-7 7 7 7" />
    </Icon>
  );
}

export function IconChevronRight({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="m9.5 5 7 7-7 7" />
    </Icon>
  );
}

export function IconMenu({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M4 7h16M4 12h16M4 17h16" />
    </Icon>
  );
}

export function IconBell({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M18 9a6 6 0 0 0-12 0c0 6-2.5 7-2.5 8.5h17C20.5 16 18 15 18 9Z" />
      <path d="M10 20.5a2 2 0 0 0 4 0" />
    </Icon>
  );
}

export function IconBellOff({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M3 3.5 20.5 21" />
      <path d="M18 9c0-3.3-2.7-6-6-6a6 6 0 0 0-5.7 4" />
      <path d="M6 9c0 3-2.5 5-2.5 6.5h12.8" />
      <path d="M18 12.5c.9 1.3 1.5 2.4 1.5 3H9" />
      <path d="M10 20.5a2 2 0 0 0 4 0" />
    </Icon>
  );
}

export function IconCreditCard({ className }: IconProps) {
  return (
    <Icon className={className}>
      <rect x="2.5" y="5" width="19" height="14" rx="2.5" />
      <path d="M2.5 10h19M6.5 15h4" />
    </Icon>
  );
}

export function IconAlert({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M12 3.5 2.8 19.5h18.4L12 3.5Z" />
      <path d="M12 9v4.5M12 16.8h.01" />
    </Icon>
  );
}

export function IconX({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="m6 6 12 12M18 6 6 18" />
    </Icon>
  );
}

export function IconChat({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5c-1.5 0-3-.4-4.2-1.1L3 20l1.1-5.3A8.5 8.5 0 1 1 21 11.5Z" />
      <path d="M8.5 10.5h7M8.5 13.5h4.5" />
    </Icon>
  );
}

export function IconSend({ className }: IconProps) {
  return (
    <Icon className={className}>
      <path d="m21 3-9.8 18-3.9-7.6L3 9.8 21 3Z" />
      <path d="M21 3 7.3 13.4M13 21l-2.4-6.2" />
    </Icon>
  );
}
