import type { Metadata } from "next";
import { AdminRatings } from "@/components/admin-ratings";

export const metadata: Metadata = {
  title: "Admin ratings",
  description: "Delete tour ratings from public tour pages.",
};


export const instant = false;
export default function AdminRatingsPage() {
  return <AdminRatings />;
}
