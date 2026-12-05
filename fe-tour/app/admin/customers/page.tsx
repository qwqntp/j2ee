import { AdminCustomers } from "@/components/admin-customers";
import { Suspense } from "react";

export const instant = false;
export default function CustomersPage() { return <Suspense fallback={null}><AdminCustomers /></Suspense>; }
