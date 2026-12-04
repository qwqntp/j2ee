"use client";

import { useEffect, useState } from "react";
import { useAdminAccess } from "@/components/admin-gate";
import { AdminEmptyState, AdminListPanel, AdminPageHeading, AdminPagination, AdminStatusBadge, AdminTableRegion } from "@/components/admin/admin-ui";
import { ApiError, listAuditLogs } from "@/lib/api";
import type { AuditLog } from "@/lib/types";
import { formatDate } from "@/lib/format";


export default function AdminAuditView() {
  const { getSession } = useAdminAccess();
  const [entries, setEntries] = useState<AuditLog[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [hasNext, setHasNext] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    async function load() {
      setLoading(true);
      try {
        const session = await getSession();
        if (!active || !session) return;
        const result = await listAuditLogs(session.accessToken, page, 20);
        if (!active) return;
        setEntries(result.content);
        setTotalPages(result.totalPages);
        setTotalElements(result.totalElements);
        setHasNext(result.hasNext);
        setError(null);
      } catch (err) {
        if (active) setError(err instanceof ApiError ? err.message : "Could not load the audit log.");
      } finally {
        if (active) setLoading(false);
      }
    }
    void load();
    return () => { active = false; };
  }, [page, getSession]);

  return (
    <div>
      <AdminPageHeading title="Audit log" description="Read-only record of sensitive administrative changes." />
      {error ? <p role="alert" className="admin-notice mt-5 text-sm text-terracotta">{error}</p> : null}
      <AdminListPanel busy={loading}>
        {!loading && !error && entries.length === 0 ? (
          <AdminEmptyState icon="history" title="No audit entries yet" description="Sensitive administrative changes will appear here." />
        ) : (
          <AdminTableRegion label="Audit log">
            <table className="w-full min-w-[720px] text-left text-sm">
              <thead className="border-b border-line text-muted">
                <tr>
                  <th scope="col" className="font-semibold">When</th>
                  <th scope="col" className="font-semibold">Entity</th>
                  <th scope="col" className="font-semibold">Action</th>
                  <th scope="col" className="font-semibold">Actor</th>
                  <th scope="col" className="font-semibold">Details</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line">
                {entries.map((entry) => (
                  <tr key={entry.id} className="align-top">
                    <td className="whitespace-nowrap px-3 py-4 text-muted">{formatDate(entry.createdAt)}</td>
                    <td className="px-3 py-4 font-medium">{entry.entityType} #{entry.entityId ?? "—"}</td>
                    <td className="px-3 py-4"><AdminStatusBadge>{entry.action}</AdminStatusBadge></td>
                    <td className="px-3 py-4 text-muted">{entry.actorAccountId ?? "unknown"}</td>
                    <td className="max-w-md break-words px-3 py-4 leading-6 text-muted">{entry.details ?? "—"}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </AdminTableRegion>
        )}
      </AdminListPanel>
      <AdminPagination page={page} totalPages={totalPages} totalElements={totalElements}
        hasNext={hasNext} loading={loading} onPageChange={setPage} />
    </div>
  );
}
