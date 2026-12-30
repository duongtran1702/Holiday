import { useState } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { atminDispatch } from '../../../core/store/reduxHook';
import { setCredentials } from '../store/authSlice';
import { authApi } from '../services/auth.api';
import { AuthRole } from '../../../core/types/index';
import { resolveSafeRedirect } from '../../../core/utils/helpers';

export const useUserLogin = () => {
    const navigate = useNavigate();
    const location = useLocation();
    const dispatch = atminDispatch();
    const redirectTarget = resolveSafeRedirect(location.state);
    const [email, setEmail] = useState("");
    const [password, setPassword] = useState("");
    const [userError, setUserError] = useState("");
    const [userLoading, setUserLoading] = useState(false);
    const [isAccountLocked, setIsAccountLocked] = useState(false);
    const [showForgotModal, setShowForgotModal] = useState(false);

    const handleUserLogin = async () => {
        if (isAccountLocked) {
            setShowForgotModal(true);
            return;
        }
        setUserError("");
        if (!email.trim() || !password.trim()) {
            setUserError("Vui lòng nhập đầy đủ email và mật khẩu.");
            return;
        }
        const emailRegex = /^[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+$/;
        if (!emailRegex.test(email.trim())) {
            setUserError("Định dạng email không hợp lệ.");
            return;
        }

        setUserLoading(true);
        try {
            const response = await authApi.login({ email: email.trim(), password, portal: 'customer' });
            const { user, accessToken } = response.data;

            let roleStr = user.role?.toLowerCase() as AuthRole;
            if (!roleStr) roleStr = "customer";

            dispatch(setCredentials({ user, accessToken, role: roleStr }));

            if (roleStr === "admin" || roleStr === "staff") { navigate("/admin"); }
            else { navigate(redirectTarget, { replace: true }); }
        } catch (error: any) {
            const { message } = error.response?.data || {};
            if (message && message.includes("ACCOUNT_LOCKED_3_ATTEMPTS")) {
                setIsAccountLocked(true);
                setShowForgotModal(true);
                setUserError(message.replace("ACCOUNT_LOCKED_3_ATTEMPTS:", "").trim());
            } else if (message) {
                setUserError(message.replace("EMAIL_NOT_VERIFIED:", "").trim());
            } else {
                setUserError("Email hoặc mật khẩu không chính xác.");
            }
        } finally {
            setUserLoading(false);
        }
    };

    const handleGoogleCredential = async (credential?: string) => {
        if (!credential) {
            setUserError("Không nhận được Google ID Token.");
            return;
        }
        setUserError("");
        setUserLoading(true);
        try {
            const response = await authApi.loginWithGoogle({ idToken: credential });
            const { user, accessToken } = response.data;

            let roleStr = user.role?.toLowerCase() as AuthRole;
            if (!roleStr) roleStr = "customer";

            dispatch(setCredentials({ user, accessToken, role: roleStr }));

            if (roleStr === "admin" || roleStr === "staff") { navigate("/admin"); }
            else { navigate(redirectTarget, { replace: true }); }
        } catch (error: any) {
            const { message } = error.response?.data || {};
            if (message) {
                setUserError(message);
            } else {
                setUserError("Đăng nhập bằng Google thất bại.");
            }
        } finally {
            setUserLoading(false);
        }
    };

    const handleGoogleError = () => {
        setUserError("Đăng nhập Google thất bại.");
    };

    return {
        email, setEmail: (val: string) => { setEmail(val); setIsAccountLocked(false); },
        password, setPassword,
        userError,
        userLoading,
        isAccountLocked,
        showForgotModal,
        setShowForgotModal,
        handleUserLogin,
        handleGoogleCredential,
        handleGoogleError,
        redirectTarget
    };
};
