"use client";

import { AdminPageHeading } from "@/components/admin/admin-ui";
import { useAdminAccess } from "@/components/admin-gate";
import { NotificationHistory } from "@/components/notifications/notification-history";

export default function NotificationsView() {
  const { account } = useAdminAccess();
  return (
    <div>
      <AdminPageHeading
        title="Notifications"
        description="Booking, payment and account events delivered to the operations console."
      />
      <div className="mt-5">
        <NotificationHistory key={account.id} variant="console" accountId={account.id} />
      </div>
    </div>
  );
}
