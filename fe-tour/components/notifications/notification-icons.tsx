import type { ComponentType } from "react";
import {
  IconAlert,
  IconBell,
  IconCalendar,
  IconCheck,
  IconClock,
  IconCreditCard,
  IconShield,
  IconX,
} from "@/components/icons";
import type { NotificationIconName, NotificationTone, NotificationVisual } from "@/lib/notifications";

const icons = {
  booking: IconCalendar,
  payment: IconCreditCard,
  "payment-failed": IconAlert,
  confirmed: IconCheck,
  cancelled: IconX,
  expired: IconClock,
  rescheduled: IconCalendar,
  security: IconShield,
  default: IconBell,
} satisfies Record<NotificationIconName, ComponentType<{ className?: string }>>;

const toneClasses: Record<NotificationTone, string> = {
  positive: "bg-sage/30 text-forest",
  warning: "bg-terracotta/15 text-terracotta",
  danger: "bg-terracotta/20 text-[#8d392a]",
  neutral: "bg-sage/20 text-forest",
};

export function NotificationIcon({
  visual,
  className = "size-10",
}: {
  visual: NotificationVisual;
  className?: string;
}) {
  const Icon = icons[visual.icon];
  return (
    <span aria-hidden="true" className={`grid shrink-0 place-items-center rounded-full ${toneClasses[visual.tone]} ${className}`}>
      <Icon className="size-5" />
    </span>
  );
}
<<<<<<< Updated upstream
=======

/** Read-only state marker used when no further action is needed. */
export function NotificationMutedIcon({ className = "size-10" }: { className?: string }) {
  return (
    <span aria-hidden="true" className={`grid shrink-0 place-items-center rounded-full bg-sage/10 text-muted ${className}`}>
      <IconBell className="size-5" />
    </span>
  );
}
>>>>>>> Stashed changes
