import Link from "next/link";
import { getAdminSections } from "@/lib/admin-navigation";
import { consoleHome } from "@/lib/admin-permissions";
import { IconCompass } from "@/components/icons";
import { AdminIcon } from "./admin-icons";

type Props = {
  pathname: string;
  activeHref: string | null;
  roleName: string | null;
  collapsed?: boolean;
  signingOut: boolean;
  onToggle?: () => void;
  onClose?: () => void;
  onSignOut: () => void;
};

export function AdminSidebar({
  pathname, activeHref, roleName, collapsed, signingOut, onToggle, onClose, onSignOut,
}: Props) {
  const labelClass = `overflow-hidden whitespace-nowrap transition-[max-width,opacity] duration-200 ease-out motion-reduce:transition-none ${collapsed ? "max-w-0 opacity-0" : "max-w-40 opacity-100"}`;
  return (
    <div className="admin-sidebar flex h-full min-h-0 flex-col bg-forest-deep text-ivory">
      <div className="flex min-h-16 shrink-0 items-center gap-2 border-b border-white/15 px-3">
        <Link href={consoleHome(roleName)} onNavigate={onClose} aria-label="Hành Trình workspace home"
          className={`flex min-h-11 min-w-0 items-center rounded-md px-2 ${collapsed ? "gap-0" : "gap-3"}`}>
          <span className="grid size-8 shrink-0 place-items-center rounded-lg bg-white/10 ring-1 ring-white/20">
            <IconCompass className="size-5" />
          </span>
          <span className={`min-w-0 ${labelClass}`}>
            <span className="block truncate font-display text-xl leading-tight">Hành Trình</span>
            <span className="block truncate text-xs text-ivory/75">Admin workspace</span>
          </span>
        </Link>
        {onClose && (
          <button type="button" onClick={onClose} aria-label="Close navigation"
            className="ml-auto grid size-11 shrink-0 cursor-pointer place-items-center rounded-md hover:bg-white/10">
            <AdminIcon name="close" />
          </button>
        )}
      </div>

      <nav aria-label="Admin" className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-3 py-5">
        <p className={`overflow-hidden px-3 text-xs font-medium whitespace-nowrap text-ivory/75 transition-all duration-200 ease-out motion-reduce:transition-none ${collapsed ? "h-0 opacity-0" : "mb-2 h-4 opacity-100"}`}>Management</p>
        <ul className="space-y-1">
          {getAdminSections(roleName).map(({ href, label, icon }) => {
            const active = activeHref === href;
            return (
              <li key={href}>
                <Link href={href} onNavigate={onClose} title={collapsed ? label : undefined}
                  aria-current={pathname === href ? "page" : active ? "location" : undefined}
                  className={`relative flex min-h-11 items-center rounded-lg border px-3 text-sm transition-[background-color,color,transform] duration-150 motion-reduce:transition-none active:scale-[0.99] motion-reduce:active:scale-100 ${
                    collapsed ? "justify-center gap-0" : "gap-3"
                  } ${
                     active ? "border-white/20 bg-white/15 font-semibold text-white before:absolute before:inset-y-2 before:left-0 before:w-0.5 before:rounded-full before:bg-sage"
                      : "border-transparent text-ivory/85 hover:bg-white/10 hover:text-white"
                  }`}>
                  <AdminIcon name={icon} className="size-5 shrink-0" />
                  <span className={labelClass}>{label}</span>
                </Link>
              </li>
            );
          })}
        </ul>
      </nav>

      <div className="space-y-1 border-t border-white/15 p-3">
        {onToggle && (
          <button type="button" onClick={onToggle} aria-expanded={!collapsed}
            aria-controls="admin-desktop-sidebar"
            title={collapsed ? "Expand sidebar" : undefined}
            className={`flex min-h-11 w-full cursor-pointer items-center rounded-lg px-3 text-sm transition-colors duration-150 hover:bg-white/10 motion-reduce:transition-none ${collapsed ? "justify-center gap-0" : "gap-3"}`}>
            <AdminIcon name="panel" className="size-5 shrink-0" />
            <span className={labelClass}>
              {collapsed ? "Expand sidebar" : "Collapse sidebar"}
            </span>
          </button>
        )}
        <button type="button" onClick={onSignOut} disabled={signingOut}
          title={collapsed ? "Sign out" : undefined}
          className={`flex min-h-11 w-full cursor-pointer items-center rounded-lg px-3 text-sm transition-colors duration-150 hover:bg-white/10 disabled:opacity-60 motion-reduce:transition-none ${collapsed ? "justify-center gap-0" : "gap-3"}`}>
          <AdminIcon name="logout" className="size-5 shrink-0" />
          <span className={labelClass}>{signingOut ? "Signing out…" : "Sign out"}</span>
        </button>
      </div>
    </div>
  );
}
