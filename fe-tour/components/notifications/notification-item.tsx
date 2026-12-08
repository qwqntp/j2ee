import Link from "next/link";
import {
  formatRelativeTime,
  notificationCategory,
  notificationHref,
  notificationVisual,
  type InAppNotification,
  type NotificationVariant,
} from "@/lib/notifications";
import { NotificationIcon } from "./notification-icons";

type Props = {
  notification: InAppNotification;
  variant: NotificationVariant;
  compact?: boolean;
  onSelect?: (notification: InAppNotification) => void;
};

export function NotificationItem({ notification, variant, compact = false, onSelect }: Props) {
  const href = notificationHref(notification, variant);
  const unread = notification.readAt === null;
  const relative = formatRelativeTime(notification.createdAt);
  const classes = [
    "group flex w-full items-start gap-3 text-left transition-colors",
    compact ? "px-3.5 py-3" : "px-4 py-4",
    unread ? "bg-[#efe8d8]/55" : "bg-transparent",
  ].join(" ");
  const interactive = `${classes} hover:bg-[#efe8d8]/80`;

  const content = (
    <>
      <NotificationIcon
        visual={notificationVisual(notification.type)}
        className={compact ? "mt-0.5 size-8" : "mt-0.5 size-9"}
      />
      <span className="min-w-0 flex-1">
        <span className="flex items-center gap-2">
          <span className="text-[9px] font-semibold uppercase tracking-[0.17em] text-[#8d4e32]">
            {notificationCategory(notification.type)}
          </span>
          {unread ? <span aria-hidden="true" className="size-1.5 rounded-full bg-terracotta" /> : null}
          {relative ? (
            <time dateTime={notification.createdAt} className="ml-auto shrink-0 whitespace-nowrap text-[11px] tabular-nums text-muted">
              {relative}
            </time>
          ) : null}
        </span>
        <span className="mt-1 block truncate text-sm font-semibold leading-snug text-charcoal">
          {notification.title}
        </span>
        <span className="mt-0.5 line-clamp-2 block text-xs leading-5 text-muted">
          {notification.message}
        </span>
        {unread ? <span className="sr-only">Unread</span> : null}
      </span>
    </>
  );

  if (href) {
    return (
      <Link href={href} onClick={() => onSelect?.(notification)} className={interactive}>
        {content}
      </Link>
    );
  }
  if (unread) {
    return (
      <button type="button" onClick={() => onSelect?.(notification)} className={`${interactive} cursor-pointer`}>
        {content}
      </button>
    );
  }
  return <div className={classes}>{content}</div>;
}
