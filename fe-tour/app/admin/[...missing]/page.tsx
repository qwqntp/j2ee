import type { Metadata } from "next";

import { notFound } from "next/navigation";

export const metadata: Metadata = { title: "Admin page not found" };

export const instant = false;

export default function UnknownAdminPage() {
  notFound();
}
