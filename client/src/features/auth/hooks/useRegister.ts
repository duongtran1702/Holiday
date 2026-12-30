import { useState, useEffect, useRef } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { atminDispatch } from '../../../core/store/reduxHook';
import { setCredentials } from '../store/authSlice';
import { authApi } from '../services/auth.api';
import { extractCooldownSeconds, resolveSafeRedirect } from '../../../core/utils/helpers';

export const useRegister = () => {
    const navigate = useNavigate();
    const location = useLocation();
    const dispatch = atminDispatch();
    const redirectTarget = resolveSafeRedirect(location.state);
    const [b2cStep, setB2cStep] = useState<"form" | "verify" | "done">("form");
    const [isRegistering, setIsRegistering] = useState(false);
    const [isResending, setIsResending] = useState(false);
    const inFlightRef = useRef(false);

    const [b2c, setB2c] = useState({ name: "", phone: "", email: "", pw: "", confirm: "" });
    const [b2cError, setB2cError] = useState("");
    const [verifyOtp, setVerifyOtp] = useState("");
    const [verifyError, setVerifyError] = useState("");
    const [verifyLocked, setVerifyLocked] = useState(false);
    const [resendCountdown, setResendCountdown] = useState(0);

    useEffect(() => {
        if (resendCountdown <= 0) return;
        const timer = setTimeout(() => setResendCountdown((c) => c - 1), 1000);
        return () => clearTimeout(timer);
    }, [resendCountdown]);

    const validateB2C = () => {
        if (!b2c.name.trim() || !b2c.phone.trim() || !b2c.email.trim() || !b2c.pw.trim()) return "Vui lòng điền đầy đủ các trường bắt buộc.";
        const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
        if (!emailRegex.test(b2c.email.trim())) return "Định dạng email không hợp lệ.";
        if (b2c.pw !== b2c.confirm) return "Mật khẩu xác nhận không khớp.";
        if (b2c.pw.length < 8) return "Mật khẩu phải có ít nhất 8 ký tự.";
        return "";
    };

    const handleB2CSubmit = async () => {
        if (inFlightRef.current || isRegistering) return;
        const e = validateB2C();
        if (e) { setB2cError(e); return; }

        inFlightRef.current = true;
        setB2cError("");
        setIsRegistering(true);
        try {
            await authApi.register({ email: b2c.email.trim(), password: b2c.pw, fullName: b2c.name.trim(), phone: b2c.phone.trim() });
            setVerifyOtp("");
            setVerifyError("");
            setVerifyLocked(false);
            setResendCountdown(60);
            setB2cStep("verify");
        } catch (err: any) {
            const errMsg = err.response?.data?.message;
            const waitSec = extractCooldownSeconds(errMsg);
            if (waitSec !== null) setResendCountdown(waitSec);
            setB2cError(errMsg || "Đăng ký thất bại");
        } finally {
            inFlightRef.current = false;
            setIsRegistering(false);
        }
    };

    const handleVerifyEmail = async () => {
        if (verifyLocked || inFlightRef.current || isRegistering) return;
        if (!/^\d{6}$/.test(verifyOtp.trim())) {
            setVerifyError("Vui lòng nhập đủ 6 chữ số xác minh.");
            return;
        }
        inFlightRef.current = true;
        setVerifyError("");
        setIsRegistering(true);
        try {
            const response = await authApi.verifyEmail({ email: b2c.email.trim(), otpCode: verifyOtp.trim() });
            const { user, accessToken } = response.data;
            const roleStr = (user.role?.toLowerCase() as any) || "customer";
            dispatch(setCredentials({ user, accessToken, role: roleStr }));
            setB2cStep("done");
        } catch (err: any) {
            const rawMsg: string = err.response?.data?.message || "Mã xác minh không hợp lệ.";
            if (rawMsg.includes("OTP_MAX_ATTEMPTS") || rawMsg.includes("OTP_EXPIRED")) {
                setVerifyLocked(true);
                setVerifyOtp("");
            }
            setVerifyError(rawMsg.replace("OTP_MAX_ATTEMPTS:", "").replace("OTP_EXPIRED:", "").trim());
        } finally {
            inFlightRef.current = false;
            setIsRegistering(false);
        }
    };

    const handleResendVerification = async () => {
        if (resendCountdown > 0 || inFlightRef.current || isResending) return;
        inFlightRef.current = true;
        setIsResending(true);
        setVerifyError("");
        setResendCountdown(60);
        try {
            await authApi.resendVerification({ email: b2c.email.trim() });
            setVerifyOtp("");
            setVerifyLocked(false);
        } catch (err: any) {
            const errMsg = err.response?.data?.message;
            const waitSec = extractCooldownSeconds(errMsg);
            setResendCountdown(waitSec ?? 0);
            setVerifyError(errMsg || "Không thể gửi lại mã xác minh.");
        } finally {
            inFlightRef.current = false;
            setIsResending(false);
        }
    };

    return {
        b2cStep, setB2cStep,
        isRegistering,
        isResending,
        b2c, setB2c,
        b2cError, setB2cError,
        handleB2CSubmit,
        handleVerifyEmail,
        handleResendVerification,
        verifyOtp, setVerifyOtp,
        verifyError,
        verifyLocked,
        resendCountdown,
        redirectTarget,
        navigate
    };
};
