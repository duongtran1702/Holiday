import { Lock, ArrowRight, Mail, AlertCircle, RefreshCw } from "lucide-react";
import { GoogleLogin } from "@react-oauth/google";
import { InputField } from "../../../core/components/common/InputField";
import { AuthLayout } from "../../../core/layout/AuthLayout";
import { useNavigate } from "react-router-dom";
import { useUserLogin } from "../hooks/useUserLogin";

export function UserLoginPage() {
  const navigate = useNavigate();
  const {
    email, setEmail,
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
  } = useUserLogin();
  const isFromCheckout = redirectTarget.includes("openCheckout=1");

  return (
    <AuthLayout
      title="Chào mừng trở lại"
      subtitle="Đăng nhập để tiếp tục quản lý cửa hàng thời trang Atmin của bạn."
      imgSrc="https://images.unsplash.com/photo-1558618666-fcd25c85cd64?w=900&h=1200&fit=crop&auto=format"
    >
      <div className="flex flex-col justify-center flex-1 px-8 py-10 max-w-md mx-auto w-full">
        <div className="mb-8">
          <div className="lg:hidden mb-4">
            <span style={{ fontFamily: "'Playfair Display', serif" }} className="text-xl font-bold italic text-primary">Holiday Fashion</span>
          </div>
          <h1 style={{ fontFamily: "'Playfair Display', serif" }} className="text-2xl font-bold text-foreground">Đăng nhập Khách hàng</h1>
          <p className="text-muted-foreground text-sm mt-1">Chào mừng bạn quay trở lại.</p>
          {isFromCheckout && (
            <div className="mt-3 p-3 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-800">
              Giỏ hàng của bạn đã được giữ nguyên. Đăng nhập để tiếp tục đặt hàng.
            </div>
          )}
        </div>

        <div className="space-y-4">
          <InputField label="Email" icon={Mail} type="email" placeholder="example@email.com" value={email} onChange={setEmail} required />
          <InputField label="Mật khẩu" icon={Lock} type="password" placeholder="••••••••" value={password} onChange={setPassword} disabled={isAccountLocked} required />
          <div className="flex justify-end mt-[-8px]">
            <button type="button" onClick={() => navigate("/forgot-password", { state: { email } })} className="text-xs font-semibold text-accent hover:underline">Quên mật khẩu?</button>
          </div>

          {userError && (
            <div className={`flex items-start gap-2.5 p-3 rounded-lg text-sm border ${userError.includes("chờ") ? "bg-amber-50 border-amber-200 text-amber-700" : "bg-red-50 border-red-200 text-red-700"}`}>
              <AlertCircle size={15} className="shrink-0 mt-0.5" />
              <p>{userError}</p>
            </div>
          )}

          <button onClick={handleUserLogin} disabled={userLoading || isAccountLocked}
            className="w-full bg-primary text-primary-foreground py-3 rounded-xl font-semibold text-sm hover:bg-primary/90 transition-all disabled:opacity-70 flex items-center justify-center gap-2">
            {userLoading ? <><RefreshCw size={14} className="animate-spin" />Đang kiểm tra...</> : isAccountLocked ? "Tài khoản tạm khóa — Vui lòng đặt lại mật khẩu" : <>Đăng nhập <ArrowRight size={14} /></>}
          </button>

          <div className="relative flex items-center gap-3 py-1">
            <div className="flex-1 border-t border-border" />
            <span className="text-xs text-muted-foreground">hoặc</span>
            <div className="flex-1 border-t border-border" />
          </div>

          <div className="flex justify-center">
            <GoogleLogin
              onSuccess={(res) => handleGoogleCredential(res.credential)}
              onError={handleGoogleError}
              theme="outline"
              size="large"
              shape="pill"
              text="signin_with"
            />
          </div>

          <p className="text-center text-sm text-muted-foreground">
            Chưa có tài khoản?{" "}
            <button onClick={() => navigate("/register", { state: { from: redirectTarget } })} className="text-accent font-semibold hover:underline">Đăng ký ngay</button>
          </p>

          <div className="text-center pt-1">
            <button
              type="button"
              onClick={() => navigate("/b2c")}
              className="text-xs text-muted-foreground hover:text-foreground hover:underline"
            >
              ← Tiếp tục xem sản phẩm chưa cần đăng nhập
            </button>
          </div>
        </div>
      </div>

      {showForgotModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 backdrop-blur-sm p-4">
          <div className="bg-card border border-border rounded-2xl max-w-sm w-full p-6 shadow-xl space-y-4">
            <div className="w-12 h-12 rounded-full bg-red-100 text-red-600 flex items-center justify-center mx-auto">
              <AlertCircle size={24} />
            </div>
            <div className="text-center space-y-1.5">
              <h3 className="text-lg font-bold text-foreground">Nhập sai mật khẩu quá 3 lần</h3>
              <p className="text-sm text-muted-foreground">
                Vì lý do bảo mật, bạn tạm thời không thể tiếp tục nhập mật khẩu cho tài khoản <span className="font-medium text-foreground">{email}</span>. Vui lòng khôi phục mật khẩu qua email.
              </p>
            </div>
            <div className="flex flex-col gap-2 pt-2">
              <button
                type="button"
                onClick={() => navigate("/forgot-password", { state: { email } })}
                className="w-full bg-primary text-primary-foreground py-2.5 rounded-xl font-semibold text-sm hover:bg-primary/90 transition-all flex items-center justify-center gap-2"
              >
                Đến trang Quên mật khẩu <ArrowRight size={14} />
              </button>
              <button
                type="button"
                onClick={() => setShowForgotModal(false)}
                className="w-full py-2 rounded-xl text-sm text-muted-foreground hover:bg-muted transition-colors"
              >
                Đóng
              </button>
            </div>
          </div>
        </div>
      )}
    </AuthLayout>
  );
}
