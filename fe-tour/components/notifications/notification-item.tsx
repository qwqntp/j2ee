import Link from "next/link";
import {
  formatRelativeTime,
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
<<<<<<< Updated upstream
    "flex w-full items-start gap-3 rounded-md text-left transition-colors",
    compact ? "min-h-14 px-2.5 py-2.5" : "min-h-16 px-3 py-4 sm:px-4",
    unread ? "border-l-2 border-forest bg-sage/15" : "border-l-2 border-transparent bg-transparent",
  ].join(" ");
  const interactive = `${classes} hover:bg-sage/25`;
=======
    "flex w-full items-start gap-3 rounded-[3px] text-left transition-colors",
    compact ? "min-h-14 px-2.5 py-2.5" : "min-h-16 px-3 py-4 sm:px-4",
    unread ? "border-l-2 border-forest bg-sage/15" : "border-l-2 border-transparent bg-transparent",
    "hover:bg-sage/25",
  ].join(" ");
>>>>>>> Stashed changes

  const content = (
    <>
      <NotificationIcon visual={notificationVisual(notification.type)} />
      <span className="min-w-0 flex-1">
        <span className="flex items-baseline gap-2">
          <span className="truncate text-sm font-semibold text-charcoal">{notification.title}</span>
          {relative ? (
            <time dateTime={notification.createdAt} className="ml-auto shrink-0 whitespace-nowrap text-[11px] text-muted">
              {relative}
            </time>
          ) : null}
        </span>
        <span className="mt-1 line-clamp-2 block text-xs leading-5 text-muted sm:text-sm">
          {notification.message}
        </span>
        {unread ? <span className="sr-only">Unread</span> : null}
      </span>
      {unread ? <span aria-hidden="true" className="mt-2 size-2 shrink-0 rounded-full bg-forest" /> : null}
    </>
  );

  if (href) {
    return (
<<<<<<< Updated upstream
      <Link href={href} onClick={() => onSelect?.(notification)} className={interactive}>
=======
      <Link href={href} onClick={() => onSelect?.(notification)} className={classes}>
>>>>>>> Stashed changes
        {content}
      </Link>
    );
  }
  if (unread) {
    return (
<<<<<<< Updated upstream
      <button type="button" onClick={() => onSelect?.(notification)} className={`${interactive} cursor-pointer`}>
=======
      <button type="button" onClick={() => onSelect?.(notification)} className={`${classes} cursor-pointer`}>
>>>>>>> Stashed changes
        {content}
      </button>
    );
  }
  return <div className={classes}>{content}</div>;
}
