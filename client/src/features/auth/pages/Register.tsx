import { User, CheckCircle, Lock, ArrowRight, Phone, Mail, AlertCircle } from "lucide-react";
import { InputField } from "../../../core/components/common/InputField";
import { AuthLayout } from "../../../core/layout/AuthLayout";
import { useRegister } from "../hooks/useRegister";

export function RegisterPage() {
  const {
    b2cStep, setB2cStep,
    isRegistering,
    isResending,
    b2c, setB2c,
    b2cError,
    handleB2CSubmit,
    handleVerifyEmail,
    handleResendVerification,
    verifyOtp, setVerifyOtp,
    verifyError,
    verifyLocked,
    resendCountdown,
    redirectTarget,
    navigate
  } = useRegister();

  return (
    <AuthLayout
      title="Tham gia cùng Holiday Fashion"
      subtitle="Tạo tài khoản mua sắm trực tuyến và nhận ưu đãi thành viên từ Holiday Fashion."
      imgSrc="https://images.unsplash.com/photo-1469334031218-e382a71b716b?w=900&h=1200&fit=crop&auto=format"
    >
      <div className="flex flex-col flex-1 px-8 py-10 max-w-lg mx-auto w-full">
        <div className="mb-7">
          <div className="lg:hidden mb-4">
            <span style={{ fontFamily: "'Playfair Display', serif" }} className="text-xl font-bold italic text-primary">Holiday Fashion</span>
          </div>
          <h1 style={{ fontFamily: "'Playfair Display', serif" }} className="text-2xl font-bold">Tạo tài khoản</h1>
          <p className="text-muted-foreground text-sm mt-1">Đăng ký tài khoản khách hàng Holiday Fashion.</p>
        </div>

        {b2cStep === "form" && (
          <div className="space-y-3.5">
            <div className="grid grid-cols-2 gap-3">
              <InputField label="Họ và tên" icon={User} placeholder="Nguyễn Văn A" value={b2c.name} onChange={(v) => setB2c(p => ({ ...p, name: v }))} required />
              <InputField label="Số điện thoại" icon={Phone} type="tel" placeholder="09xx xxx xxx" value={b2c.phone} onChange={(v) => setB2c(p => ({ ...p, phone: v }))} required />
            </div>
            <InputField label="Email" icon={Mail} type="email" placeholder="email@example.com" value={b2c.email} onChange={(v) => setB2c(p => ({ ...p, email: v }))} required />
            <div className="grid grid-cols-2 gap-3">
              <InputField label="Mật khẩu" icon={Lock} type="password" placeholder="••••••••" value={b2c.pw} onChange={(v) => setB2c(p => ({ ...p, pw: v }))} required hint="Tối thiểu 8 ký tự" />
              <InputField label="Xác nhận mật khẩu" icon={Lock} type="password" placeholder="••••••••" value={b2c.confirm} onChange={(v) => setB2c(p => ({ ...p, confirm: v }))} required />
            </div>
            {b2cError && <div className="flex items-center gap-2 p-3 bg-red-50 border border-red-200 rounded-lg text-sm text-red-700"><AlertCircle size={14} />{b2cError}</div>}
            <button onClick={handleB2CSubmit} disabled={isRegistering}
              className="w-full bg-primary text-primary-foreground py-3 rounded-xl font-semibold text-sm hover:bg-primary/90 transition-all disabled:opacity-70 flex items-center justify-center gap-2">
              {isRegistering ? "Đang đăng ký..." : "Đăng ký tài khoản"} <ArrowRight size={14} />
            </button>
          </div>
        )}

        {b2cStep === "verify" && (
          <div className="space-y-4 py-2">
            <div className="p-3 bg-blue-50 border border-blue-200 rounded-lg text-sm text-blue-800">
              Mã xác minh gồm 6 chữ số đã được gửi tới <strong>{b2c.email}</strong>. Vui lòng kiểm tra hòm thư để kích hoạt tài khoản.
            </div>
            <InputField
              label="Mã xác minh email (6 chữ số)"
              icon={Mail}
              type="text"
              placeholder="123456"
              value={verifyOtp}
              onChange={(v) => { if (/^\d{0,6}$/.test(v)) setVerifyOtp(v); }}
              disabled={verifyLocked}
              required
            />
            {verifyError && (
              <div className="flex items-center gap-2 p-3 bg-red-50 border border-red-200 rounded-lg text-sm text-red-700">
                <AlertCircle size={14} />{verifyError}
              </div>
            )}
            <button
              onClick={handleVerifyEmail}
              disabled={isRegistering || verifyLocked}
              className="w-full bg-primary text-primary-foreground py-3 rounded-xl font-semibold text-sm hover:bg-primary/90 transition-all disabled:opacity-70 flex items-center justify-center gap-2"
            >
              {isRegistering ? "Đang xác minh..." : verifyLocked ? "Vui lòng gửi lại mã mới" : <>Xác minh & Hoàn tất <ArrowRight size={14} /></>}
            </button>
            <div className="flex items-center justify-between text-xs pt-1">
              <button type="button" onClick={() => setB2cStep("form")} className="text-muted-foreground hover:text-foreground">
                Quay lại sửa thông tin
              </button>
              {resendCountdown > 0 ? (
                <span className="text-muted-foreground">Gửi lại mã ({resendCountdown}s)</span>
              ) : (
                <button type="button" onClick={handleResendVerification} disabled={isResending} className="text-accent font-semibold hover:underline disabled:opacity-50">
                  {isResending ? "Đang gửi..." : "Gửi lại mã xác minh"}
                </button>
              )}
            </div>
          </div>
        )}

        {b2cStep === "done" && (
          <div className="text-center space-y-4 py-4">
            <div className="w-16 h-16 bg-emerald-100 rounded-full flex items-center justify-center mx-auto">
              <CheckCircle size={32} className="text-emerald-600" />
            </div>
            <div>
              <h3 style={{ fontFamily: "'Playfair Display', serif" }} className="text-xl font-bold text-emerald-700">Đăng ký thành công!</h3>
              <p className="text-sm text-muted-foreground mt-2">Chào mừng <strong>{b2c.name || "bạn"}</strong> đến với Holiday Fashion. Tài khoản đã sẵn sàng để mua sắm.</p>
            </div>
            <button onClick={() => navigate(redirectTarget, { replace: true })} className="w-full bg-primary text-primary-foreground py-3 rounded-xl font-semibold text-sm hover:bg-primary/90 transition-all flex items-center justify-center gap-2">
              {redirectTarget.includes("openCheckout=1") ? "Tiếp tục đặt hàng" : "Bắt đầu mua sắm"} <ArrowRight size={14} />
            </button>
          </div>
        )}

        <p className="text-center text-sm text-muted-foreground mt-6">
          Đã có tài khoản?{" "}
          <button onClick={() => navigate("/login", { state: { from: redirectTarget } })} className="text-accent font-semibold hover:underline">Đăng nhập</button>
        </p>
      </div>
    </AuthLayout>
  );
}
