import React, { useState, useRef } from "react";
import { User, X, AlertTriangle, Camera, Lock } from "lucide-react";
import { useSelector, useDispatch } from "react-redux";
import { toast } from "sonner";
import { RootState } from "../../store/store";
import { updateUser } from "../../../features/auth";
import { userApi } from "../../../features/profile/services/user.api";
import { authApi } from "../../../features/auth/services/auth.api";

export function ProfileModal({ onClose }: { onClose: () => void }) {
  const dispatch = useDispatch();
  const user = useSelector((state: RootState) => state.auth.user);
  const [tab, setTab] = useState<"info" | "password">("info");
  const [avatarPreview, setAvatarPreview] = useState<string | null>(null);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [form, setForm] = useState({
    name: user?.fullName || "",
    email: user?.email || "",
    phone: user?.phone || "",
    address: user?.address || "",
  });
  const [pwForm, setPwForm] = useState({ current: "", next: "", confirm: "" });
  const [saved, setSaved] = useState(false);
  const [loading, setLoading] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);

  const handleFile = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (file) {
      setAvatarPreview(URL.createObjectURL(file));
      setSelectedFile(file);
    }
  };

  const handleSaveInfo = async () => {
    if (form.phone && !form.phone.match(/^(0|\+84)[0-9]{9}$/)) {
      toast.error("Số điện thoại không hợp lệ (phải bắt đầu bằng 0 hoặc +84 và có 10 chữ số)");
      return;
    }
    const toastId = toast.loading("Đang cập nhật thông tin...");
    try {
      setLoading(true);
      let updatedUser = { ...user };
      if (selectedFile) {
        toast.loading("Đang tải ảnh lên...", { id: toastId });
        const res = await userApi.uploadAvatar(selectedFile);
        updatedUser = { ...updatedUser, ...res.data };
      }
      toast.loading("Đang lưu thông tin...", { id: toastId });
      const profileRes = await userApi.updateProfile({
        fullName: form.name,
        phone: form.phone,
        address: form.address,
      });
      updatedUser = { ...updatedUser, ...profileRes.data };
      dispatch(updateUser(updatedUser as any));
      toast.success("Cập nhật thông tin thành công!", { id: toastId });
      onClose();
    } catch (err: any) {
      toast.error(err.response?.data?.message || "Cập nhật thất bại. Vui lòng thử lại sau.", { id: toastId });
    } finally {
      setLoading(false);
    }
  };

  const handleSavePassword = async () => {
    if (pwForm.next.length < 8) {
      toast.error("Mật khẩu mới phải có ít nhất 8 ký tự");
      return;
    }
    if (pwForm.next !== pwForm.confirm) {
      toast.error("Mật khẩu không khớp");
      return;
    }
    const toastId = toast.loading("Đang đổi mật khẩu...");
    try {
      await authApi.changePassword({
        oldPassword: pwForm.current,
        newPassword: pwForm.next,
        confirmPassword: pwForm.confirm,
      });
      setSaved(true);
      toast.success("Đổi mật khẩu thành công!", { id: toastId });
      setTimeout(() => setSaved(false), 2000);
      setPwForm({ current: "", next: "", confirm: "" });
    } catch (err: any) {
      toast.error(
        err.response?.data?.message || "Đổi mật khẩu thất bại. Vui lòng kiểm tra lại mật khẩu hiện tại.",
        { id: toastId }
      );
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="profile-modal-title"
      onClick={onClose}
    >
      <div className="absolute inset-0 bg-black/50 backdrop-blur-sm" />
      <div
        className="relative bg-card text-card-foreground rounded-2xl shadow-2xl w-full max-w-md max-h-[90vh] flex flex-col overflow-hidden border border-border"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="bg-primary text-primary-foreground px-6 py-5 flex items-center justify-between shrink-0">
          <div>
            <h2 id="profile-modal-title" className="text-lg font-semibold">
              Tài khoản của tôi
            </h2>
            <p className="text-primary-foreground/65 text-xs mt-0.5">Quản lý thông tin & bảo mật</p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Đóng hộp thoại tài khoản"
            className="text-primary-foreground/65 hover:text-primary-foreground p-1 rounded-full"
          >
            <X size={18} />
          </button>
        </div>

        <div className="flex border-b border-border shrink-0">
          {[
            { key: "info", icon: User, label: "Thông tin" },
            { key: "password", icon: Lock, label: "Mật khẩu" },
          ]
            .filter((t) => !(t.key === "password" && user?.authProvider === "GOOGLE"))
            .map((t) => (
              <button
                key={t.key}
                type="button"
                onClick={() => setTab(t.key as any)}
                className={`flex-1 flex items-center justify-center gap-1.5 py-3 text-xs font-medium border-b-2 transition-colors ${
                  tab === t.key
                    ? "border-accent text-accent"
                    : "border-transparent text-muted-foreground hover:text-foreground"
                }`}
              >
                <t.icon size={14} />
                {t.label}
              </button>
            ))}
        </div>

        <div className="px-6 py-5 overflow-y-auto flex-1">
          {tab === "info" && (
            <div className="space-y-4">
              <div className="flex flex-col items-center gap-2">
                <div className="relative">
                  <div className="w-20 h-20 rounded-full bg-muted overflow-hidden border-2 border-border">
                    {avatarPreview || user?.avatarUrl ? (
                      <img src={avatarPreview || user?.avatarUrl} alt="Avatar" className="w-full h-full object-cover" />
                    ) : (
                      <div className="w-full h-full flex items-center justify-center text-2xl font-bold text-muted-foreground">
                        {form.name ? form.name.charAt(0).toUpperCase() : "U"}
                      </div>
                    )}
                  </div>
                  <button
                    type="button"
                    onClick={() => fileRef.current?.click()}
                    aria-label="Tải ảnh đại diện"
                    className="absolute -bottom-1 -right-1 w-7 h-7 bg-accent text-white rounded-full flex items-center justify-center shadow-md hover:opacity-90"
                  >
                    <Camera size={13} />
                  </button>
                  <input ref={fileRef} type="file" accept="image/*" className="hidden" onChange={handleFile} />
                </div>
                <p className="text-xs text-muted-foreground">Nhấp camera để đổi ảnh đại diện</p>
              </div>
              <div className="space-y-3">
                {[
                  { label: "Họ và tên", key: "name", type: "text" },
                  { label: "Email", key: "email", type: "email" },
                  { label: "Số điện thoại", key: "phone", type: "tel" },
                  { label: "Địa chỉ nhận hàng", key: "address", type: "text" },
                ].map((f) => (
                  <div key={f.key}>
                    <label className="block text-xs font-medium mb-1">{f.label}</label>
                    <input
                      type={f.type}
                      value={(form as any)[f.key]}
                      onChange={(e) => setForm((p) => ({ ...p, [f.key]: e.target.value }))}
                      disabled={f.key === "email"}
                      className={`w-full text-sm px-3 py-2.5 bg-input-background border border-border rounded-lg ${
                        f.key === "email" ? "opacity-60 cursor-not-allowed" : ""
                      }`}
                    />
                  </div>
                ))}
              </div>
              <button
                type="button"
                onClick={handleSaveInfo}
                disabled={loading}
                className="w-full py-2.5 rounded-lg text-sm font-medium bg-primary text-primary-foreground hover:opacity-90 disabled:opacity-50"
              >
                {loading ? "Đang lưu..." : "Lưu thông tin"}
              </button>
            </div>
          )}

          {tab === "password" && (
            <div className="space-y-4">
              <div className="p-3 bg-amber-50 border border-amber-200 rounded-lg text-xs text-amber-800 flex gap-2">
                <AlertTriangle size={14} className="shrink-0 mt-0.5" />
                Mật khẩu mới phải có ít nhất 8 ký tự, bao gồm chữ hoa và chữ số.
              </div>
              {[
                { label: "Mật khẩu hiện tại", key: "current" },
                { label: "Mật khẩu mới", key: "next" },
                { label: "Xác nhận mật khẩu mới", key: "confirm" },
              ].map((f) => (
                <div key={f.key}>
                  <label className="block text-xs font-medium mb-1">{f.label}</label>
                  <input
                    type="password"
                    value={(pwForm as any)[f.key]}
                    onChange={(e) => setPwForm((p) => ({ ...p, [f.key]: e.target.value }))}
                    placeholder="••••••••"
                    className="w-full text-sm px-3 py-2.5 bg-input-background border border-border rounded-lg"
                  />
                </div>
              ))}
              {pwForm.next && pwForm.confirm && pwForm.next !== pwForm.confirm && (
                <p className="text-xs text-destructive">Mật khẩu không khớp</p>
              )}
              <button
                type="button"
                onClick={handleSavePassword}
                disabled={!pwForm.current || !pwForm.next || pwForm.next !== pwForm.confirm}
                className={`w-full py-2.5 rounded-lg text-sm font-medium ${
                  saved ? "bg-emerald-600 text-white" : "bg-primary text-primary-foreground hover:opacity-90 disabled:opacity-40"
                }`}
              >
                {saved ? "✓ Đã đổi mật khẩu" : "Đổi mật khẩu"}
              </button>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
