import type { Metadata } from "next";

import { AdminCustomers } from "@/components/admin-customers";
import { Suspense } from "react";

export const metadata: Metadata = {
  title: "Admin customers",
  description: "Look up customers and their bookings.",
};

export const instant = false;
export default function CustomersPage() { return <Suspense fallback={null}><AdminCustomers /></Suspense>; }
