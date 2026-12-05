import type { Metadata } from "next";
import NotificationsView from "./notifications-view";

export const metadata: Metadata = {
  title: "Admin notifications",
  description: "Booking, payment and account updates for the operations console.",
};

export const instant = false;

export default function AdminNotificationsPage() {
  return <NotificationsView />;
}
