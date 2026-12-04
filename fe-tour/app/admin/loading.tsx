import { AdminTableSkeleton } from "@/components/admin/admin-skeletons";

export default function AdminLoading() {
  return (
    <div className="min-w-0">
      <AdminTableSkeleton label="Loading admin workspace…" filters={3} pagination />
    </div>
  );
}
