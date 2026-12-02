import React, { useState, useMemo, useEffect } from 'react';
import { Outlet, NavLink, useNavigate, Link, useLocation } from 'react-router-dom';
import {
  LayoutDashboard,
  LineChart,
  Cpu,
  Car,
  PackageCheck,
  Building2,
  Receipt,
  TicketPercent,
  BadgeDollarSign,
  Users,
  MessageSquareCheck,
  CalendarDays,
  Search,
  LogOut,
  ChevronLeft,
  ChevronRight,
  Sun,
  Moon,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { Logo } from '@/components/Logo';
import { NotificationBellDropdown, type SharedNotificationItem } from '@/components/NotificationBellDropdown';
import { cn, formatCurrencyVND } from '@/lib/utils';
import { AdminThemeProvider, useAdminTheme } from '@/context/AdminThemeContext';
import { adminDashboardService } from '@/features/admin-portal/services/admin-dashboard.service';
import type { UrgentDeposit } from '@/types/admin-dashboard.types';

interface NavItem {
  to: string;
  label: string;
  icon: React.ComponentType<{ className?: string }>;
  badgeCount?: number;
}

interface NavGroup {
  id: string;
  title: string;
  items: NavItem[];
}

const ADMIN_SEEN_STORAGE_KEY = 'autohub_admin_seen_notifications_v1';

const loadAdminSeenIds = (): Set<string> => {
  try {
    const raw = window.localStorage.getItem(ADMIN_SEEN_STORAGE_KEY);
    if (!raw) return new Set();
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return new Set();
    return new Set(parsed.filter((item): item is string => typeof item === 'string'));
  } catch {
    return new Set();
  }
};

const AdminLayoutContent: React.FC = () => {
  const { pathname } = useLocation();
  const user = useAuthStore((s) => s.user);
  const logout = useAuthStore((s) => s.logout);
  const navigate = useNavigate();
  const { isDarkMode, toggleTheme } = useAdminTheme();

  const [isCollapsed, setIsCollapsed] = useState(false);
  const [showNotifications, setShowNotifications] = useState(false);
  const [showUserMenu, setShowUserMenu] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [urgentDeposits, setUrgentDeposits] = useState<Array<UrgentDeposit & { dueAtIso: string }>>([]);
  const [seenIds, setSeenIds] = useState<Set<string>>(() => loadAdminSeenIds());

  useEffect(() => {
    const controller = new AbortController();
    adminDashboardService
      .getDashboardOverview(controller.signal)
      .then((overview) => {
        if (overview?.urgentDeposits) {
          const fetchedAt = Date.now();
          setUrgentDeposits(
            overview.urgentDeposits.map((dep) => ({
              ...dep,
              dueAtIso: new Date(fetchedAt + dep.remainingSeconds * 1000).toISOString(),
            }))
          );
        }
      })
      .catch(() => {
        // Leave empty honestly when overview endpoint fails
      });
    return () => controller.abort();
  }, []);

  const adminNotificationItems: SharedNotificationItem[] = useMemo(
    () =>
      urgentDeposits.map((dep) => ({
        id: `ADMIN_DEPOSIT:${dep.id}`,
        title: `Phiếu cọc ${dep.depositCode}`,
        subtitle: `${dep.carModel} • ${formatCurrencyVND(dep.depositAmount)}`,
        badgeLabel: dep.remainingSeconds <= 0 ? 'Đã quá hạn 72h' : 'Sắp hết hạn 72h',
        priorityGroup: 'RED',
        targetPath: `/admin/refund-approval?highlight=${dep.id}`,
        dueAt: dep.dueAtIso,
        overdue: dep.remainingSeconds <= 0,
      })),
    [urgentDeposits]
  );

  const persistAdminSeenIds = (next: Set<string>) => {
    try {
      window.localStorage.setItem(ADMIN_SEEN_STORAGE_KEY, JSON.stringify(Array.from(next).slice(-100)));
    } catch {
      // ignore storage quota
    }
  };

  const handleMarkAdminSeen = (id: string) => {
    setSeenIds((prev) => {
      if (prev.has(id)) return prev;
      const next = new Set(prev);
      next.add(id);
      persistAdminSeenIds(next);
      return next;
    });
  };

  const handleMarkAllAdminSeen = () => {
    const next = new Set(seenIds);
    for (const item of adminNotificationItems) {
      next.add(item.id);
    }
    setSeenIds(next);
    persistAdminSeenIds(next);
  };

  const navigationGroups: NavGroup[] = useMemo(
    () => [
      {
        id: 'executive',
        title: 'Điều hành & báo cáo',
        items: [
          {
            to: '/admin/dashboard',
            label: 'Tổng quan điều hành',
            icon: LayoutDashboard,
          },
          {
            to: '/admin/analytics',
            label: 'Phân tích & hành vi',
            icon: LineChart,
          },
          {
            to: '/admin/system-monitor',
            label: 'Giám sát hệ thống',
            icon: Cpu,
          },
        ],
      },
      {
        id: 'automotive-master',
        title: 'Danh mục xe & showroom',
        items: [
          {
            to: '/admin/cars-master',
            label: 'Dòng xe & xe lái thử',
            icon: Car,
          },
          {
            to: '/admin/accessories-master',
            label: 'Phụ kiện & tồn kho',
            icon: PackageCheck,
          },
          {
            to: '/admin/showrooms',
            label: 'Mạng lưới showroom',
            icon: Building2,
          },
        ],
      },
      {
        id: 'finance-policies',
        title: 'Tài chính & chính sách',
        items: [
          {
            to: '/admin/fees',
            label: 'Biểu phí & lãi suất',
            icon: Receipt,
          },
          {
            to: '/admin/vouchers',
            label: 'Khuyến mại & mã giảm giá',
            icon: TicketPercent,
          },
          {
            to: '/admin/refund-approval',
            label: 'Phê duyệt hoàn cọc 72h',
            icon: BadgeDollarSign,
          },
        ],
      },
      {
        id: 'system-governance',
        title: 'Quản trị hệ thống',
        items: [
          {
            to: '/admin/users-rbac',
            label: 'Người dùng & phân quyền',
            icon: Users,
          },
          {
            to: '/admin/staff-schedules',
            label: 'Lịch trực & ca làm',
            icon: CalendarDays,
          },
          {
            to: '/admin/reviews',
            label: 'Kiểm duyệt đánh giá',
            icon: MessageSquareCheck,
          },
        ],
      },
    ],
    []
  );

  return (
    <div className="min-h-screen flex font-sans antialiased bg-[var(--bg)] text-[var(--text)]">
      {/* Admin Sidebar */}
      <aside
        className={cn(
          'border-r border-[var(--line)] bg-[var(--surface)] flex flex-col justify-between transition-all duration-200 z-30 select-none flex-shrink-0 sticky top-0 h-screen',
          isCollapsed ? 'w-20' : 'w-68'
        )}
      >
        <div className="flex flex-col h-full overflow-hidden">
          <div className="p-4 h-16 border-b border-[var(--line)] flex items-center justify-between">
            <Link to="/" className="hover:opacity-90 transition-opacity">
              <Logo variant={isCollapsed ? 'icon-only' : 'horizontal'} size="sm" />
            </Link>
            <button
              type="button"
              onClick={() => setIsCollapsed(!isCollapsed)}
              className="w-8 h-8 rounded-[var(--radius-sm)] border border-[var(--line)] bg-[var(--surface-subtle)] hover:bg-[var(--surface-muted)] text-[var(--text-secondary)] flex items-center justify-center transition-colors cursor-pointer"
              title={isCollapsed ? 'Mở rộng menu' : 'Thu gọn menu'}
              aria-label={isCollapsed ? 'Mở rộng menu' : 'Thu gọn menu'}
            >
              {isCollapsed ? <ChevronRight className="w-4 h-4" /> : <ChevronLeft className="w-4 h-4" />}
            </button>
          </div>

          <nav className="flex-1 overflow-y-auto px-3 py-4 space-y-5">
            {navigationGroups.map((group) => (
              <div key={group.id} className="space-y-1">
                {!isCollapsed && (
                  <div className="px-2.5 pb-1 text-[12px] font-medium text-[var(--text-muted)]">
                    {group.title}
                  </div>
                )}
                {group.items.map((item) => {
                  const Icon = item.icon;
                  return (
                    <NavLink
                      key={item.to}
                      to={item.to}
                      className={({ isActive }) =>
                        cn(
                          'flex items-center gap-3 px-2.5 py-2 rounded-[var(--radius-sm)] text-[13px] font-medium transition-colors group relative',
                          isActive
                            ? 'bg-[var(--accent-soft)] text-[var(--accent)] font-semibold'
                            : 'text-[var(--text-secondary)] hover:text-[var(--text)] hover:bg-[var(--surface-subtle)]'
                        )
                      }
                      title={isCollapsed ? item.label : undefined}
                    >
                      {({ isActive }) => (
                        <>
                          <Icon
                            className={cn(
                              'w-4 h-4 flex-shrink-0',
                              isActive ? 'text-[var(--accent)]' : 'text-[var(--text-muted)] group-hover:text-[var(--text)]'
                            )}
                          />
                          {!isCollapsed && (
                            <span className="truncate">{item.label}</span>
                          )}
                        </>
                      )}
                    </NavLink>
                  );
                })}
              </div>
            ))}
          </nav>
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 flex flex-col min-w-0 h-screen overflow-hidden">
        <header className="sticky top-0 h-16 px-6 bg-[var(--surface)] border-b border-[var(--line)] flex items-center justify-between flex-shrink-0 z-30">
          <div className="relative w-72 sm:w-80 md:w-96">
            <Search className="w-4 h-4 text-[var(--text-muted)] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm kiếm xe, số VIN, mã cọc, đơn hàng..."
              className="w-full pl-9 pr-4 py-1.5 text-[13px] rounded-[var(--radius)] bg-[var(--surface-subtle)] border border-[var(--line)] text-[var(--text)] placeholder:text-[var(--text-muted)] focus:outline-none focus:bg-[var(--surface)] focus:border-[var(--accent)] transition-colors"
            />
          </div>

          <div className="flex items-center gap-2.5">
            <button
              type="button"
              onClick={toggleTheme}
              className="w-9 h-9 rounded-[var(--radius-sm)] border border-[var(--line)] bg-[var(--surface)] hover:bg-[var(--surface-subtle)] text-[var(--text-secondary)] flex items-center justify-center transition-colors cursor-pointer"
              title={isDarkMode ? 'Chuyển sang giao diện sáng' : 'Chuyển sang giao diện tối'}
              aria-label="Đổi giao diện sáng/tối"
            >
              {isDarkMode ? <Sun className="w-4 h-4" /> : <Moon className="w-4 h-4" />}
            </button>

            <NotificationBellDropdown
              title="Phiếu cọc 72h sắp hết hạn"
              count={adminNotificationItems.length}
              countSuffix="phiếu"
              items={adminNotificationItems}
              seenIds={seenIds}
              isOpen={showNotifications}
              onToggle={() => {
                setShowNotifications(!showNotifications);
                setShowUserMenu(false);
              }}
              onClose={() => setShowNotifications(false)}
              onSelectItem={(item) => {
                handleMarkAdminSeen(item.id);
                navigate(item.targetPath);
              }}
              onMarkAllSeen={handleMarkAllAdminSeen}
              emptyText="Hiện không có phiếu cọc nào sắp hết hạn."
              footerLink={{ to: '/admin/refund-approval', label: 'Xem hồ sơ hoàn cọc' }}
              ariaLabel="Thông báo cọc xe"
            />

            <div className="relative">
              <button
                type="button"
                onClick={() => {
                  setShowUserMenu(!showUserMenu);
                  setShowNotifications(false);
                }}
                className="w-9 h-9 rounded-full flex items-center justify-center font-semibold text-sm bg-[var(--accent-soft)] text-[var(--accent)] border border-[var(--line)] cursor-pointer"
                title={`Quản trị viên: ${user?.fullName || 'Admin'}`}
                aria-label="Tài khoản quản trị viên"
              >
                {(user?.fullName || 'A').charAt(0).toUpperCase()}
              </button>

              {showUserMenu && (
                <div className="absolute right-0 mt-2 w-56 bg-[var(--surface)] border border-[var(--line)] rounded-[var(--radius)] shadow-lg p-3 space-y-2 z-50 text-[13px] animate-fadeIn">
                  <div className="border-b border-[var(--line)] pb-2">
                    <div className="font-semibold text-[var(--text)]">{user?.fullName || 'Quản trị viên'}</div>
                    <div className="text-[12px] text-[var(--text-muted)] truncate">
                      {user?.email || 'admin@autohub.vn'}
                    </div>
                  </div>

                  <div className="space-y-0.5">
                    <Link
                      to="/admin/users-rbac"
                      onClick={() => setShowUserMenu(false)}
                      className="block px-2.5 py-1.5 rounded-[var(--radius-sm)] hover:bg-[var(--surface-subtle)] text-[var(--text-secondary)] hover:text-[var(--text)] transition-colors"
                    >
                      Quản lý tài khoản & quyền
                    </Link>
                    <Link
                      to="/cars"
                      onClick={() => setShowUserMenu(false)}
                      className="block px-2.5 py-1.5 rounded-[var(--radius-sm)] hover:bg-[var(--surface-subtle)] text-[var(--text-secondary)] hover:text-[var(--text)] transition-colors"
                    >
                      Xem showroom khách hàng
                    </Link>
                  </div>

                  <div className="border-t border-[var(--line)] pt-2">
                    <button
                      type="button"
                      onClick={() => {
                        logout();
                        navigate('/admin/login');
                      }}
                      className="w-full flex items-center gap-2 px-2.5 py-1.5 rounded-[var(--radius-sm)] text-[var(--status-danger)] hover:bg-[var(--status-danger-bg)] transition-colors cursor-pointer text-left font-medium"
                    >
                      <LogOut className="w-4 h-4" />
                      <span>Đăng xuất</span>
                    </button>
                  </div>
                </div>
              )}
            </div>
          </div>
        </header>

        <main className="flex-1 p-6 lg:p-8 overflow-y-auto bg-[var(--bg)]">
          <div key={pathname} className="animate-pageTransition w-full">
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  );
};

export const AdminLayout: React.FC = () => {
  return (
    <AdminThemeProvider>
      <AdminLayoutContent />
    </AdminThemeProvider>
  );
};
