import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { FileClock, Search, Loader2 } from "lucide-react";
import { auditLogApi } from "../services/auditLog.api";
import { PageControls } from "../../../core/components/common/PageControls";

export function AdminAuditLogs() {
  const [page, setPage] = useState(0);
  const [entityType, setEntityType] = useState("");
  const [action, setAction] = useState("");
  const [actorId, setActorId] = useState("");

  const { data, isLoading, error } = useQuery({
    queryKey: ["admin_audit_logs", page, entityType, action, actorId],
    queryFn: () =>
      auditLogApi.getAuditLogs({
        page,
        size: 25,
        entityType: entityType.trim() || undefined,
        action: action.trim() || undefined,
        actorId: actorId.trim() || undefined,
      }),
  });

  const logs = data?.data?.content || [];
  const totalPages = data?.data?.totalPages || 0;

  return (
    <div className="space-y-4">
      <div className="sticky top-0 z-20 -mx-5 -mt-5 px-5 py-3.5 sticky-glass border-b border-border flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold flex items-center gap-2">
            <FileClock size={20} className="text-accent" />
            Nhật ký kiểm toán hệ thống (Audit Logs)
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
            Theo dõi thay đổi phân quyền, tài khoản, tồn kho, đổi trả và xử lý tài chính
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="relative">
            <Search size={13} className="absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <input
              value={entityType}
              onChange={(e) => {
                setPage(0);
                setEntityType(e.target.value);
              }}
              placeholder="Entity (USER, RETURN...)"
              className="text-xs pl-8 pr-3 py-1.5 bg-card border border-border rounded-lg w-40"
            />
          </div>
          <input
            value={action}
            onChange={(e) => {
              setPage(0);
              setAction(e.target.value);
            }}
            placeholder="Action..."
            className="text-xs px-3 py-1.5 bg-card border border-border rounded-lg w-36"
          />
          <input
            value={actorId}
            onChange={(e) => {
              setPage(0);
              setActorId(e.target.value);
            }}
            placeholder="Actor / Email..."
            className="text-xs px-3 py-1.5 bg-card border border-border rounded-lg w-40"
          />
        </div>
      </div>

      <div className="bg-card border border-border rounded-xl overflow-hidden shadow-xs">
        <div className="max-h-[68vh] overflow-auto">
          <table className="w-full text-sm sticky-table">
            <thead>
              <tr>
                {["Thời gian", "Service", "Tác nhân", "Hành động", "Đối tượng", "Tóm tắt"].map((h) => (
                  <th key={h} className="px-4 py-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider">
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {isLoading ? (
                <tr><td colSpan={6} className="text-center py-12"><Loader2 className="animate-spin mx-auto text-accent" /></td></tr>
              ) : error ? (
                <tr><td colSpan={6} className="text-center py-10 text-destructive">Lỗi tải nhật ký kiểm toán</td></tr>
              ) : logs.length === 0 ? (
                <tr><td colSpan={6} className="text-center py-10 text-muted-foreground">Không có bản ghi phù hợp.</td></tr>
              ) : (
                logs.map((log) => (
                  <tr key={log.id} className="hover:bg-muted/30">
                    <td className="px-4 py-3 font-mono text-xs whitespace-nowrap">
                      {new Date(log.createdAt).toLocaleString("vi-VN")}
                    </td>
                    <td className="px-4 py-3 text-xs font-mono text-muted-foreground">{log.sourceService}</td>
                    <td className="px-4 py-3 text-xs font-medium">{log.actorId}</td>
                    <td className="px-4 py-3">
                      <span className="text-[11px] font-mono px-2 py-0.5 rounded bg-muted text-foreground">
                        {log.action}
                      </span>
                    </td>
                    <td className="px-4 py-3 font-mono text-xs">
                      {log.entityType} · {log.entityId}
                    </td>
                    <td className="px-4 py-3 text-xs text-muted-foreground max-w-xs truncate" title={log.summary || ""}>
                      {log.summary || "—"}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        <PageControls page={page} totalPages={totalPages} onPageChange={setPage} />
      </div>
    </div>
  );
}
