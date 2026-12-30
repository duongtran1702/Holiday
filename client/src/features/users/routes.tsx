import { AdminUsers } from './pages/AdminUsers';
import { AdminCustomers } from './pages/AdminCustomers';
import { AdminAuditLogs } from './pages/AdminAuditLogs';

export const userAdminRoutes = [
    { path: 'users', element: <AdminUsers /> },
    { path: 'customers', element: <AdminCustomers /> },
    { path: 'audit-logs', element: <AdminAuditLogs /> }
];
