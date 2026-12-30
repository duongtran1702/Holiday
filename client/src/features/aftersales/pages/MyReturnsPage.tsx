import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { ArrowLeft, RotateCcw, Loader2, Package, Banknote, Image as ImageIcon } from "lucide-react";
import { StatusBadge } from "../../../core/components/common/StatusBadge";
import { PageControls } from "../../../core/components/common/PageControls";
import { fmt } from "../../../core/utils/format";
import { getImageUrl } from "../../../core/utils/callApi";
import { aftersalesApi, RETURN_REASON_LABELS } from "../services/aftersales.api";

export function MyReturnsPage() {
  const navigate = useNavigate();
  const [page, setPage] = useState(0);

  const { data, isLoading, error } = useQuery({
    queryKey: ["my_returns", page],
    queryFn: () => aftersalesApi.getMyReturns(page, 12),
  });

  const pageData = data?.data;
  const returnsList = pageData?.content || [];

  return (
    <div className="min-h-screen bg-background">
      <header className="sticky top-0 z-20 sticky-glass border-b border-border">
        <div className="max-w-5xl mx-auto px-4 h-16 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => navigate("/b2c/orders")}
              aria-label="Quay lại lịch sử đơn hàng"
              className="w-9 h-9 rounded-full flex items-center justify-center hover:bg-muted transition-colors"
            >
              <ArrowLeft size={18} />
            </button>
            <div>
              <h1 className="text-xl font-bold leading-none">Yêu cầu đổi trả của tôi</h1>
              <p className="text-xs text-muted-foreground mt-1">Theo dõi trạng thái kiểm duyệt & hoàn tiền</p>
            </div>
          </div>
          <button
            type="button"
            onClick={() => navigate("/b2c/orders")}
            className="text-xs font-medium px-3.5 py-2 rounded-xl border border-border bg-card hover:border-accent transition-colors"
          >
            Xem đơn hàng để tạo yêu cầu
          </button>
        </div>
      </header>

      <main className="max-w-5xl mx-auto px-4 py-6 space-y-4">
        {isLoading ? (
          <div className="flex justify-center py-20">
            <Loader2 className="animate-spin text-accent w-8 h-8" />
          </div>
        ) : error ? (
          <div className="bg-card border border-destructive/30 rounded-2xl p-8 text-center text-destructive text-sm">
            Không thể tải danh sách yêu cầu đổi trả. Vui lòng thử lại sau.
          </div>
        ) : returnsList.length === 0 ? (
          <div className="bg-card border border-border rounded-2xl p-12 text-center space-y-3">
            <div className="w-14 h-14 rounded-full bg-muted flex items-center justify-center mx-auto text-muted-foreground">
              <RotateCcw size={24} />
            </div>
            <h2 className="text-lg font-semibold">Chưa có yêu cầu đổi trả nào</h2>
            <p className="text-sm text-muted-foreground max-w-md mx-auto">
              Bạn có thể gửi yêu cầu đổi size hoặc hoàn tiền trực tiếp từ chi tiết đơn hàng đã giao trong vòng 7 ngày.
            </p>
            <button
              type="button"
              onClick={() => navigate("/b2c/orders")}
              className="mt-2 px-5 py-2.5 rounded-xl bg-primary text-primary-foreground text-sm font-medium hover:opacity-90 transition-opacity"
            >
              Đi đến Đơn hàng của tôi
            </button>
          </div>
        ) : (
          <div className="space-y-4">
            {returnsList.map((ret) => (
              <div key={ret.id} className="bg-card border border-border rounded-2xl p-5 shadow-xs space-y-4">
                <div className="flex flex-wrap items-start justify-between gap-3 pb-3 border-b border-border/70">
                  <div>
                    <div className="flex items-center gap-2.5 flex-wrap">
                      <span className="font-mono text-sm font-bold text-foreground">Đơn #{ret.orderCode}</span>
                      <StatusBadge status={ret.status} />
                      <span className="text-xs px-2.5 py-0.5 rounded-full bg-muted text-foreground font-medium">
                        {ret.resolution === "EXCHANGE" ? "Đổi sản phẩm" : "Hoàn tiền"}
                      </span>
                    </div>
                    <p className="text-xs text-muted-foreground mt-1.5">
                      Lý do: <strong className="text-foreground">{RETURN_REASON_LABELS[ret.reasonCode] || ret.reasonCode}</strong> · Tạo lúc{" "}
                      {new Date(ret.createdAt).toLocaleString("vi-VN")}
                    </p>
                  </div>
                  {typeof ret.refundAmount === "number" && ret.refundAmount > 0 && (
                    <div className="text-right">
                      <p className="text-xs text-muted-foreground">Giá trị hoàn dự kiến</p>
                      <p className="text-base font-bold font-mono text-accent">{fmt(ret.refundAmount)}</p>
                    </div>
                  )}
                </div>

                <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                  {ret.items.map((item) => (
                    <div key={item.id} className="flex items-center gap-3 p-2.5 rounded-xl bg-muted/40 border border-border/60">
                      <img
                        src={getImageUrl(item.imageUrl) || "https://placehold.co/64x64?text=Holiday"}
                        alt={item.productName}
                        className="w-12 h-12 rounded-lg object-cover border border-border shrink-0"
                      />
                      <div className="min-w-0 flex-1">
                        <p className="text-sm font-medium truncate">{item.productName}</p>
                        <p className="text-xs text-muted-foreground">
                          Size {item.selectedSize || "—"}
                          {item.selectedColor ? ` · Màu ${item.selectedColor}` : ""} · SL: {item.quantity}
                        </p>
                      </div>
                      <span className="text-xs font-mono font-semibold shrink-0">{fmt(item.unitPrice)}</span>
                    </div>
                  ))}
                </div>

                {(ret.maskedRefundBankInfo || ret.note || ret.rejectionReason || (ret.photoUrls && ret.photoUrls.length > 0)) && (
                  <div className="pt-2 space-y-2 text-xs">
                    {ret.maskedRefundBankInfo && (
                      <p className="flex items-center gap-1.5 text-muted-foreground">
                        <Banknote size={14} className="text-accent" />
                        Tài khoản hoàn tiền: <span className="font-mono text-foreground">{ret.maskedRefundBankInfo}</span>
                      </p>
                    )}
                    {ret.note && (
                      <p className="flex items-center gap-1.5 text-muted-foreground">
                        <Package size={14} /> Ghi chú: <span className="text-foreground">{ret.note}</span>
                      </p>
                    )}
                    {ret.rejectionReason && (
                      <p className="p-2.5 rounded-lg bg-destructive/10 text-destructive font-medium">
                        Lý do từ chối: {ret.rejectionReason}
                      </p>
                    )}
                    {ret.photoUrls && ret.photoUrls.length > 0 && (
                      <div className="flex items-center gap-2 pt-1 flex-wrap">
                        <span className="text-muted-foreground flex items-center gap-1">
                          <ImageIcon size={13} /> Minh chứng:
                        </span>
                        {ret.photoUrls.map((url, idx) => (
                          <a
                            key={`${url}-${idx}`}
                            href={getImageUrl(url)}
                            target="_blank"
                            rel="noreferrer"
                            className="w-11 h-11 rounded-lg overflow-hidden border border-border hover:border-accent transition-colors"
                          >
                            <img src={getImageUrl(url)} alt={`Ảnh ${idx + 1}`} className="w-full h-full object-cover" />
                          </a>
                        ))}
                      </div>
                    )}
                  </div>
                )}
              </div>
            ))}

            <PageControls
              page={page}
              totalPages={pageData?.totalPages || 0}
              onPageChange={setPage}
              variant="centered"
            />
          </div>
        )}
      </main>
    </div>
  );
}
