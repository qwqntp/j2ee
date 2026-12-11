import type { Metadata } from "next";

import { AdminPayments } from "@/components/admin-payments";


export const metadata: Metadata = {
  title: "Admin payments",
  description: "Review payments and reconcile online transactions.",
};

export const instant = false;
export default function AdminPaymentsPage() {
  return <AdminPayments />;
}
