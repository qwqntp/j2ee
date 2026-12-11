import type { Metadata } from "next";

import AdminAuditView from "./audit-view";

export const metadata: Metadata = {
  title: "Admin audit log",
  description: "Review administrator actions recorded by the console.",
};

export const instant = false;

export default function AdminAuditPage() {
  return <AdminAuditView />;
}
