import React from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { atminSelector } from '../store/reduxHook';
import { AuthRole } from '../types/index';

interface PrivateRouterProps {
    children: React.ReactNode;
    allowedRoles?: AuthRole[];
}

export const PrivateRouter: React.FC<PrivateRouterProps> = ({ children, allowedRoles }) => {
    const location = useLocation();
    const { isAuthenticated, userRole } = atminSelector((state) => state.auth);

    if (!isAuthenticated) {
        const from = `${location.pathname}${location.search}`;
        return <Navigate to="/login" replace state={{ from }} />;
    }

    if (allowedRoles && userRole && !allowedRoles.includes(userRole)) {
        return <Navigate to="/" replace />; // Handle unauthorized
    }

    return <>{children}</>;
};
