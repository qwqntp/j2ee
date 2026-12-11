import type { Metadata } from "next";

import { AdminDepartures } from "@/components/admin-departures";


export const metadata: Metadata = {
  title: "Admin departures",
  description: "Manage tour departure schedules and capacity.",
};

export const instant = false;
export default function AdminDeparturesPage() {
  return <AdminDepartures />;
}
