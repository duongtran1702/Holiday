import { Outlet, useNavigate } from "react-router-dom";
import { LogOut, Shield, ShieldCheck } from "lucide-react";
import { countPerms } from "../utils/helpers";
import { AdminSidebar } from "./AdminSidebar";
import { atminDispatch, atminSelector } from "../store/reduxHook";
import { logout } from "../../features/auth";
import { allPermissions, permissionsToPermSet } from "../utils/permissions";
import { NotificationMenu } from "./NotificationMenu";

export function LayoutAtmin() {
  const navigate = useNavigate();
  const dispatch = atminDispatch();
  const { userRole, user } = atminSelector((state) => state.auth);

  const isAdmin = userRole === "admin";
  const staffPerms = isAdmin ? allPermissions() : permissionsToPermSet(user?.permissions);

  const staffInfo = isAdmin
    ? { initials: user?.fullName ? user.fullName[0] : "A", name: user?.fullName || "Admin User", badge: "Quản trị viên" }
    : { initials: user?.fullName ? user.fullName[0] : "S", name: user?.fullName || "Staff", badge: "Nhân viên" };

  const handleLogout = () => {
    dispatch(logout());
    navigate("/admin-login");
  };

  return (
    <div className="flex h-screen bg-background overflow-hidden">
      <AdminSidebar userRole={userRole} staffPerms={staffPerms} user={user} />
      <main className="flex-1 flex flex-col min-w-0 overflow-hidden">
        <header className="sticky top-0 z-30 shrink-0 sticky-glass-card border-b border-border px-5 py-2.5 flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            {!isAdmin ? (
              <span className="inline-flex items-center gap-1.5 text-xs font-medium text-amber-800 bg-amber-50 border border-amber-200 px-2.5 py-1 rounded-full">
                <Shield size={12} /> Chế độ Nhân viên
              </span>
            ) : (
              <span className="text-xs font-medium text-muted-foreground tracking-wide uppercase">
                Holiday Operations Console
              </span>
            )}
          </div>
          <div className="flex items-center gap-3">
            {(isAdmin || staffPerms?.reports?.view) && <NotificationMenu />}
            {!isAdmin && (
              <div className="hidden sm:flex items-center gap-1.5 text-xs text-muted-foreground bg-muted px-3 py-1.5 rounded-lg">
                <ShieldCheck size={13} className="text-accent" />
                <span>{countPerms(staffPerms)} quyền</span>
              </div>
            )}
            <div className="flex items-center gap-2 border-l border-border pl-3">
              {user?.avatarUrl ? (
                <img src={user.avatarUrl} alt="" className="w-7 h-7 rounded-full object-cover shrink-0 border border-border" />
              ) : (
                <div className={`w-7 h-7 rounded-full flex items-center justify-center text-xs font-bold text-white ${isAdmin ? "bg-accent" : "bg-amber-600"}`}>
                  {staffInfo.initials}
                </div>
              )}
              <div className="hidden sm:block">
                <p className="text-xs font-semibold leading-none">{staffInfo.name}</p>
                <p className="text-[11px] text-muted-foreground mt-0.5">{staffInfo.badge}</p>
              </div>
            </div>
            <span className="text-xs text-muted-foreground font-mono hidden md:block">
              {new Date().toLocaleDateString("vi-VN")}
            </span>
            <button
              type="button"
              onClick={handleLogout}
              className="flex items-center gap-1.5 text-xs font-medium text-muted-foreground hover:text-destructive border-l border-border pl-3 py-1 transition-colors"
            >
              <LogOut size={14} /> Đăng xuất
            </button>
          </div>
        </header>

        <div className="flex-1 overflow-y-auto p-5">
          <Outlet context={{ staffPerms, userRole }} />
        </div>
      </main>
    </div>
  );
}
