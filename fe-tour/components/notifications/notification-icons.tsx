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
  positive: "border-forest/20 bg-sage/25 text-forest",
  warning: "border-[#8d4e32]/25 bg-terracotta/10 text-[#8d4e32]",
  danger: "border-[#8d392a]/25 bg-terracotta/15 text-[#8d392a]",
  neutral: "border-forest/15 bg-[#efe8d8]/60 text-forest",
};

export function NotificationIcon({
  visual,
  className = "size-9",
}: {
  visual: NotificationVisual;
  className?: string;
}) {
  const Icon = icons[visual.icon];
  return (
    <span aria-hidden="true" className={`grid shrink-0 place-items-center rounded-full border ${toneClasses[visual.tone]} ${className}`}>
      <Icon className="size-[17px]" />
    </span>
  );
}
