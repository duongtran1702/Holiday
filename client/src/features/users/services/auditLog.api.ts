import { callApi } from "../../../core/utils/callApi";
import { ApiResponse, PageResponse } from "../../../core/types";

export interface AuditLogDto {
  id: string;
  sourceService: string;
  actorId: string;
  action: string;
  entityType: string;
  entityId: string;
  summary?: string;
  ip?: string;
  createdAt: string;
}

export const auditLogApi = {
  getAuditLogs: (params: {
    page?: number;
    size?: number;
    actorId?: string;
    action?: string;
    entityType?: string;
  }) => {
    const q = new URLSearchParams();
    q.set("page", String(params.page ?? 0));
    q.set("size", String(params.size ?? 25));
    if (params.actorId) q.set("actorId", params.actorId);
    if (params.action) q.set("action", params.action);
    if (params.entityType) q.set("entityType", params.entityType);
    return callApi<ApiResponse<PageResponse<AuditLogDto>>>(`/admin/audit-logs?${q.toString()}`, "GET");
  },
};
