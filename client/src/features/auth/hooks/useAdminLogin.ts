import { useState, useEffect, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { atminDispatch } from '../../../core/store/reduxHook';
import { setCredentials } from '../store/authSlice';
import { authApi } from '../services/auth.api';
import { AuthRole } from '../../../core/types/index';
import { extractCooldownSeconds } from '../../../core/utils/helpers';

export const useAdminLogin = () => {
    const navigate = useNavigate();
    const dispatch = atminDispatch();
    const [adminEmail, setAdminEmail] = useState("");
    const [adminPw, setAdminPw] = useState("");
    const [adminStep, setAdminStep] = useState<"creds" | "otp" | "locked">("creds");
    const [otp, setOtp] = useState(["", "", "", "", "", ""]);
    const [challengeId, setChallengeId] = useState<string | undefined>(undefined);
    const [adminError, setAdminError] = useState("");
    const [adminLoading, setAdminLoading] = useState(false);
    const [resendingOtp, setResendingOtp] = useState(false);
    const [failCount, setFailCount] = useState(0);
    const [countdown, setCountdown] = useState(0);
    const otpRefs = useRef<(HTMLInputElement | null)[]>([]);
    const inFlightRef = useRef(false);

    useEffect(() => {
        if (countdown <= 0) return;
        const t = setTimeout(() => setCountdown(c => c - 1), 1000);
        return () => clearTimeout(t);
    }, [countdown]);

    const handleAdminCreds = async () => {
        if (inFlightRef.current || adminLoading) return;
        setAdminError("");
        if (!adminEmail.trim() || !adminPw.trim()) { setAdminError("Vui lòng nhập đầy đủ thông tin."); return; }
        const emailRegex = /^[^\s@]+@[^\s@.]+(?:\.[^\s@.]+)+$/;
        if (!emailRegex.test(adminEmail.trim())) { setAdminError("Định dạng email không hợp lệ."); return; }
        if (failCount >= 5) { setAdminStep("locked"); setCountdown(1800); return; }

        inFlightRef.current = true;
        setAdminLoading(true);
        try {
            const response = await authApi.login({ email: adminEmail.trim(), password: adminPw, portal: 'admin' });
            const { user, require2fa, accessToken } = response.data;
            
            const roleStr = user.role?.toLowerCase() as AuthRole;
            if (roleStr !== "admin" && roleStr !== "staff") {
                setAdminError("Tài khoản không có quyền truy cập hệ thống quản trị.");
                return;
            }
            
            if (require2fa) {
                setChallengeId((response.data as any).challengeId);
                setAdminStep("otp");
                setCountdown(60);
            } else {
                dispatch(setCredentials({ user, accessToken, role: roleStr }));
                navigate("/admin");
            }
        } catch (err: any) {
            const errMsg = err.response?.data?.message;
            const waitSec = extractCooldownSeconds(errMsg);
            if (waitSec !== null) {
                setCountdown(waitSec);
                setAdminError(errMsg);
                return;
            }
            const next = failCount + 1;
            setFailCount(next);
            if (next >= 5) { setAdminStep("locked"); setCountdown(1800); return; }
            setAdminError(errMsg || `Sai thông tin đăng nhập. Còn ${5 - next} lần thử.`);
        } finally {
            inFlightRef.current = false;
            setAdminLoading(false);
        }
    };

    const handleResendOtp = async () => {
        if (countdown > 0 || inFlightRef.current || resendingOtp) return;
        setAdminError("");
        inFlightRef.current = true;
        setResendingOtp(true);
        setCountdown(60);
        
        try {
            const response = await authApi.login({ email: adminEmail.trim(), password: adminPw, portal: 'admin' });
            if ((response.data as any)?.challengeId) {
                setChallengeId((response.data as any).challengeId);
            }
            setOtp(["", "", "", "", "", ""]);
            otpRefs.current[0]?.focus();
        } catch (err: any) {
            const errMsg = err.response?.data?.message;
            const waitSec = extractCooldownSeconds(errMsg);
            setCountdown(waitSec ?? 0);
            setAdminError(errMsg || "Không thể gửi lại mã OTP.");
        } finally {
            inFlightRef.current = false;
            setResendingOtp(false);
        }
    };

    const handleOtpInput = (idx: number, val: string) => {
        const v = val.replace(/\D/, "").slice(-1);
        const next = [...otp]; next[idx] = v;
        setOtp(next);
        if (v && idx < 5) otpRefs.current[idx + 1]?.focus();
    };

    const handleOtpVerify = async () => {
        const code = otp.join("");
        if (code.length < 6 || inFlightRef.current || adminLoading) return;
        inFlightRef.current = true;
        setAdminLoading(true);
        
        try {
            const response = await authApi.verify2fa({ email: adminEmail.trim(), otpCode: code, challengeId });
            const { user, accessToken } = response.data;
            
            const roleStr = user.role?.toLowerCase() as AuthRole;
            dispatch(setCredentials({ user, accessToken, role: roleStr }));
            
            navigate("/admin");
        } catch (err: any) {
            setAdminError(err.response?.data?.message || "Mã OTP không hợp lệ hoặc đã hết hạn.");
            setOtp(["", "", "", "", "", ""]);
            otpRefs.current[0]?.focus();
        } finally {
            inFlightRef.current = false;
            setAdminLoading(false);
        }
    };

    return {
        adminEmail, setAdminEmail,
        adminPw, setAdminPw,
        adminStep, setAdminStep,
        otp, setOtp,
        adminError, setAdminError,
        adminLoading,
        resendingOtp,
        failCount, setFailCount,
        countdown, setCountdown,
        otpRefs,
        handleAdminCreds,
        handleResendOtp,
        handleOtpInput,
        handleOtpVerify
    };
};
