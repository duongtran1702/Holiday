import { useState } from "react";
import {
  LayoutDashboard,
  ShoppingCart,
  Store,
  Boxes,
  RotateCcw,
  CreditCard,
  Percent,
  MessageSquare,
  Users,
  UserCheck,
  FileClock,
  Settings,
  ChevronLeft,
  ChevronRight,
  type LucideIcon,
} from "lucide-react";
import { NavLink } from "react-router-dom";
import { PermSet, AuthRole, UserInfo } from "../types";

interface AdminSidebarProps {
  userRole: AuthRole;
  staffPerms: PermSet;
  user: UserInfo | null;
}

interface NavItem {
  to: string;
  icon: LucideIcon;
  label: string;
  show: boolean;
}

interface NavSection {
  title?: string;
  items: NavItem[];
}

export function AdminSidebar({ userRole, staffPerms, user }: AdminSidebarProps) {
  const isAdmin = userRole === "admin";
  const [collapsed, setCollapsed] = useState(() => localStorage.getItem("admin_sidebar_collapsed") === "true");

  const toggleCollapsed = () => {
    setCollapsed((prev) => {
      const next = !prev;
      localStorage.setItem("admin_sidebar_collapsed", String(next));
      return next;
    });
  };

  const navSections: NavSection[] = [
    {
      items: [
        { to: "/admin/dashboard", icon: LayoutDashboard, label: "Tổng quan", show: isAdmin || !!staffPerms.reports?.view },
      ],
    },
    {
      title: "Cửa hàng",
      items: [
        { to: "/admin/products", icon: Store, label: "Sản phẩm cửa hàng", show: isAdmin || !!staffPerms.products?.view },
        { to: "/admin/orders", icon: ShoppingCart, label: "Đơn hàng", show: isAdmin || !!staffPerms.orders?.view },
        { to: "/admin/promotions", icon: Percent, label: "Khuyến mãi", show: isAdmin || !!staffPerms.promotions?.view },
        { to: "/admin/payments", icon: CreditCard, label: "Thanh toán & Hoàn tiền", show: isAdmin || !!staffPerms.payments?.view },
      ],
    },
    {
      title: "Kho hàng",
      items: [
        { to: "/admin/inventory", icon: Boxes, label: "Tồn kho & Biến động", show: isAdmin || !!staffPerms.products?.view || !!staffPerms.inventory?.view },
        { to: "/admin/returns", icon: RotateCcw, label: "Đổi trả & Nhập hoàn", show: isAdmin || !!staffPerms.returns?.view },
      ],
    },
    {
      title: "Khách hàng & Hỗ trợ",
      items: [
        { to: "/admin/inbox", icon: MessageSquare, label: "Hộp thư & AI", show: isAdmin || !!staffPerms.inbox?.view },
        { to: "/admin/customers", icon: UserCheck, label: "Khách hàng", show: isAdmin },
      ],
    },
    {
      title: "Hệ thống & Nhân sự",
      items: [
        { to: "/admin/users", icon: Users, label: "Nhân sự & Phân quyền", show: isAdmin },
        { to: "/admin/audit-logs", icon: FileClock, label: "Nhật ký kiểm toán", show: isAdmin },
      ],
    },
    {
      title: "Cá nhân",
      items: [
        { to: "/admin/settings", icon: Settings, label: "Hồ sơ & Bảo mật", show: true },
      ],
    },
  ]
    .map((section) => ({
      ...section,
      items: section.items.filter((item) => item.show),
    }))
    .filter((section) => section.items.length > 0);

  const staffInitials = isAdmin
    ? (user?.fullName ? user.fullName[0] : "A")
    : (user?.fullName ? user.fullName[0] : "S");
  const staffName = user?.fullName || (isAdmin ? "Admin User" : "Staff");
  const staffBadge = isAdmin ? "Quản trị viên" : "Nhân viên";

  const navLinkClass = ({ isActive }: { isActive: boolean }) =>
    `w-full flex items-center ${collapsed ? "justify-center px-2" : "gap-2.5 px-2.5"} py-2 rounded-lg text-[13px] transition-colors ${
      isActive
        ? "bg-accent text-accent-foreground font-medium shadow-xs"
        : "text-white/75 hover:text-white hover:bg-white/10"
    }`;

  return (
    <aside className={`sticky top-0 h-screen ${collapsed ? "w-16" : "w-64"} bg-primary text-primary-foreground flex flex-col shrink-0 border-r border-white/10 transition-all duration-200`}>
      <div className={`${collapsed ? "px-2 py-4" : "px-5 py-5"} border-b border-white/10 flex items-center ${collapsed ? "flex-col gap-2" : "justify-between gap-2"}`}>
        <div className="flex items-center gap-2.5 min-w-0">
          <div className="w-8 h-8 rounded-lg bg-accent flex items-center justify-center shrink-0">
            <span style={{ fontFamily: "var(--font-display)" }} className="text-white font-bold text-base italic">H</span>
          </div>
          {!collapsed && (
            <div className="min-w-0">
              <p style={{ fontFamily: "var(--font-display)" }} className="font-bold text-lg leading-none italic">Holiday</p>
              <p className="text-[11px] text-white/60 mt-0.5 truncate">{isAdmin ? "Bảng điều khiển Admin" : "Cổng Nhân viên"}</p>
            </div>
          )}
        </div>
        <button
          type="button"
          onClick={toggleCollapsed}
          title={collapsed ? "Mở rộng menu" : "Thu gọn menu"}
          aria-label={collapsed ? "Mở rộng menu" : "Thu gọn menu"}
          className="p-1.5 rounded-lg text-white/60 hover:text-white hover:bg-white/10 transition-colors shrink-0"
        >
          {collapsed ? <ChevronRight size={16} /> : <ChevronLeft size={16} />}
        </button>
      </div>

      <nav className="flex-1 p-3 space-y-1 overflow-y-auto" aria-label="Điều hướng quản trị">
        {navSections.map((section, idx) => (
          <div key={section.title || `section-${idx}`} className={idx > 0 ? "pt-2.5 mt-2 border-t border-white/10 space-y-1" : "space-y-1"}>
            {section.title && !collapsed && (
              <div className="pt-1 pb-1 px-3">
                <p className="text-[10px] font-semibold uppercase tracking-widest text-white/45">
                  {section.title}
                </p>
              </div>
            )}
            {section.items.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                className={navLinkClass}
                title={item.label}
              >
                <item.icon size={15} className="shrink-0" />
                {!collapsed && <span className="truncate">{item.label}</span>}
              </NavLink>
            ))}
          </div>
        ))}
      </nav>

      <div className={`${collapsed ? "p-2.5" : "p-3.5"} border-t border-white/10`}>
        <div className={`flex items-center ${collapsed ? "justify-center" : "gap-2.5"}`}>
          {user?.avatarUrl ? (
            <img src={user.avatarUrl} alt="" className="w-8 h-8 rounded-full object-cover shrink-0 border border-white/20" />
          ) : (
            <div className={`w-8 h-8 rounded-full flex items-center justify-center text-xs font-bold text-white shrink-0 ${isAdmin ? "bg-accent" : "bg-amber-600"}`}>
              {staffInitials}
            </div>
          )}
          {!collapsed && (
            <div className="flex-1 min-w-0">
              <p className="text-xs font-semibold truncate">{staffName}</p>
              <p className="text-[11px] text-white/60 truncate">{staffBadge}</p>
            </div>
          )}
        </div>
      </div>
    </aside>
  );
}
