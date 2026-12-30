import { createBrowserRouter, Navigate } from 'react-router-dom';
import App from '../../App';
import { LayoutAtmin } from '../layout/LayoutAtmin';
import { PrivateRouter } from './PrivateRouter';
import { NotFoundPage } from '../../pages/NotFoundPage';

// --- Features ---
import { authRoutes } from '../../features/auth';
import { orderAdminRoutes, orderCustomerRoutes } from '../../features/orders';
import { productAdminRoutes, B2CPortal } from '../../features/products';
import { userAdminRoutes } from '../../features/users';
import { promotionAdminRoutes, promotionUserRoutes } from '../../features/promotions';
import { inboxAdminRoutes } from '../../features/inbox';
import { dashboardAdminRoutes } from '../../features/dashboard';
import { paymentRoutes, paymentAdminRoutes } from '../../features/payment';
import { aftersalesAdminRoutes, aftersalesCustomerRoutes } from '../../features/aftersales';
import { wishlistCustomerRoutes } from '../../features/wishlist';
import { AdminProfile } from '../../features/profile/pages/AdminProfile';

export const routers = createBrowserRouter([
    {
        path: '/',
        element: <App />, 
    },
    ...authRoutes, // Import từ Feature Auth
    {
        path: '/admin',
        element: (
            <PrivateRouter allowedRoles={['admin', 'staff']}>
                <LayoutAtmin />
            </PrivateRouter>
        ),
        children: [
            { index: true, element: <Navigate to="dashboard" replace /> },
            ...dashboardAdminRoutes,
            ...orderAdminRoutes,
            ...productAdminRoutes,
            ...aftersalesAdminRoutes,
            ...paymentAdminRoutes,
            ...userAdminRoutes,
            ...promotionAdminRoutes,
            ...inboxAdminRoutes,
            { path: 'settings', element: <AdminProfile /> },
        ]
    },
    {
        path: '/b2c',
        children: [
            {
                index: true,
                element: <B2CPortal />
            },
            ...orderCustomerRoutes.map(r => ({
                path: r.path,
                element: (
                    <PrivateRouter allowedRoles={['customer']}>
                        {r.element}
                    </PrivateRouter>
                )
            })),
            ...aftersalesCustomerRoutes.map(r => ({
                path: r.path,
                element: (
                    <PrivateRouter allowedRoles={['customer']}>
                        {r.element}
                    </PrivateRouter>
                )
            })),
            ...promotionUserRoutes.map(r => ({
                path: r.path,
                element: (
                    <PrivateRouter allowedRoles={['customer']}>
                        {r.element}
                    </PrivateRouter>
                )
            })),
            ...wishlistCustomerRoutes.map(r => ({
                path: r.path,
                element: (
                    <PrivateRouter allowedRoles={['customer']}>
                        {r.element}
                    </PrivateRouter>
                )
            }))
        ]
    },
    ...paymentRoutes,
    {
        path: '*',
        element: <NotFoundPage />,
    },
]);
