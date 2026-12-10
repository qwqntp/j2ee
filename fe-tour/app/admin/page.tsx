import type { Metadata } from "next";
import { AdminDashboard } from "@/components/admin-dashboard";

export const metadata: Metadata = { title: "Admin dashboard" };

export const instant = false;

export default function AdminPage() {
  return <AdminDashboard />;
}
