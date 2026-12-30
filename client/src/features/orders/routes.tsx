import { AdminOrders } from './pages/AdminOrders';
import { OrderHistoryPage } from './pages/OrderHistoryPage';

export const orderAdminRoutes = [
    { path: 'orders', element: <AdminOrders /> }
];

export const orderCustomerRoutes = [
    { path: 'orders', element: <OrderHistoryPage /> }
];
