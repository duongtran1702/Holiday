import { useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  Plus,
  CheckCircle,
  Edit,
  Trash2,
  AlertTriangle,
  Loader2,
  Boxes,
  Search,
  LayoutGrid,
  List,
  ChevronDown,
  ChevronRight,
  RefreshCw,
  Tag,
  Clock,
  EyeOff,
  Images,
} from "lucide-react";
import { fmt } from "../../../core/utils/format";
import { useAdminProducts } from "../hooks/useAdminProducts";
import { ProductFormModal } from "../components/ProductFormModal";
import {
  ProductDto,
  getProductBadges,
  getProductCategories,
  getProductPricing,
  sortSizes,
} from "../services/productService";
import { ProductImageSlideshow } from "../../../core/components/common/ProductImageSlideshow";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "../../../core/components/ui/overlay/AlertDialog";

type StatusFilter = "all" | "active" | "low-stock" | "out-of-stock" | "on-sale" | "draft";
type SortOption = "newest" | "name-asc" | "price-asc" | "price-desc" | "stock-asc";
type ViewMode = "grouped" | "table";

interface ProductMetrics {
  totalStock: number;
  lowVariants: number;
  outVariants: number;
  isDraft: boolean;
  isScheduled: boolean;
  isOutOfStock: boolean;
  isLowStock: boolean;
  hasSale: boolean;
  statusLabel: string;
  statusTone: string;
}

function getProductMetrics(p: ProductDto): ProductMetrics {
  const stockEntries = Object.entries(p.stock || {});
  const totalStock = stockEntries.reduce((s, [, v]) => s + (Number(v) || 0), 0);
  const lowVariants = stockEntries.filter(([, v]) => Number(v) > 0 && Number(v) <= 5).length;
  const outVariants = stockEntries.filter(([, v]) => Number(v) <= 0).length;
  const isDraft = (p.status || "ACTIVE").toUpperCase() !== "ACTIVE";
  const isScheduled = Boolean(p.availableFrom && new Date(p.availableFrom).getTime() > Date.now());
  const isOutOfStock = totalStock <= 0;
  const isLowStock = !isOutOfStock && (lowVariants > 0 || outVariants > 0);
  const hasSale = getProductPricing(p.price, p.salePrice).hasSale;

  if (isDraft) {
    return {
      totalStock, lowVariants, outVariants, isDraft, isScheduled, isOutOfStock, isLowStock, hasSale,
      statusLabel: "Bản nháp",
      statusTone: "bg-muted text-muted-foreground",
    };
  }
  if (isScheduled) {
    return {
      totalStock, lowVariants, outVariants, isDraft, isScheduled, isOutOfStock, isLowStock, hasSale,
      statusLabel: "Chờ mở bán",
      statusTone: "bg-blue-100 text-blue-700",
    };
  }
  if (isOutOfStock) {
    return {
      totalStock, lowVariants, outVariants, isDraft, isScheduled, isOutOfStock, isLowStock, hasSale,
      statusLabel: "Hết hàng",
      statusTone: "bg-red-100 text-red-700",
    };
  }
  if (isLowStock) {
    return {
      totalStock, lowVariants, outVariants, isDraft, isScheduled, isOutOfStock, isLowStock, hasSale,
      statusLabel: "Sắp hết",
      statusTone: "bg-amber-100 text-amber-800",
    };
  }
  return {
    totalStock, lowVariants, outVariants, isDraft, isScheduled, isOutOfStock, isLowStock, hasSale,
    statusLabel: "Đang bán",
    statusTone: "bg-emerald-100 text-emerald-700",
  };
}

export function AdminProducts() {
  const navigate = useNavigate();
  const { products, loading, error, deleteProduct, isDeleting, refetch } = useAdminProducts();
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [editingProduct, setEditingProduct] = useState<ProductDto | null>(null);
  const [productToDelete, setProductToDelete] = useState<string | null>(null);

  const [search, setSearch] = useState("");
  const [selectedCategory, setSelectedCategory] = useState("Tất cả");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("all");
  const [sortBy, setSortBy] = useState<SortOption>("newest");
  const [viewMode, setViewMode] = useState<ViewMode>("grouped");
  const [collapsedCategories, setCollapsedCategories] = useState<Record<string, boolean>>({});

  const handleAddNew = () => {
    setEditingProduct(null);
    setIsModalOpen(true);
  };

  const handleEdit = (product: ProductDto) => {
    setEditingProduct(product);
    setIsModalOpen(true);
  };

  const confirmDelete = () => {
    if (productToDelete) {
      deleteProduct(productToDelete);
      setProductToDelete(null);
    }
  };

  const enriched = useMemo(
    () => products.map((p) => ({ product: p, metrics: getProductMetrics(p) })),
    [products]
  );

  const summary = useMemo(() => {
    let active = 0;
    let attention = 0;
    let onSale = 0;
    let draftOrScheduled = 0;
    let totalUnits = 0;

    for (const { metrics } of enriched) {
      totalUnits += metrics.totalStock;
      if (!metrics.isDraft && !metrics.isScheduled && !metrics.isOutOfStock) active++;
      if (metrics.isLowStock || metrics.isOutOfStock) attention++;
      if (metrics.hasSale) onSale++;
      if (metrics.isDraft || metrics.isScheduled) draftOrScheduled++;
    }

    return {
      total: enriched.length,
      active,
      attention,
      onSale,
      draftOrScheduled,
      totalUnits,
    };
  }, [enriched]);

  const categoryCounts = useMemo(() => {
    const map = new Map<string, number>();
    for (const { product } of enriched) {
      const cats = getProductCategories(product);
      const targetCats = cats.length > 0 ? cats : ["Chưa phân loại"];
      for (const cat of targetCats) {
        map.set(cat, (map.get(cat) || 0) + 1);
      }
    }
    return Array.from(map.entries()).sort((a, b) => a[0].localeCompare(b[0], "vi"));
  }, [enriched]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = enriched.filter(({ product, metrics }) => {
      if (selectedCategory !== "Tất cả") {
        const cats = getProductCategories(product);
        const targetCats = cats.length > 0 ? cats : ["Chưa phân loại"];
        if (!targetCats.includes(selectedCategory)) return false;
      }

      switch (statusFilter) {
        case "active":
          if (metrics.isDraft || metrics.isScheduled || metrics.isOutOfStock) return false;
          break;
        case "low-stock":
          if (!metrics.isLowStock && !metrics.isOutOfStock) return false;
          break;
        case "out-of-stock":
          if (!metrics.isOutOfStock) return false;
          break;
        case "on-sale":
          if (!metrics.hasSale) return false;
          break;
        case "draft":
          if (!metrics.isDraft && !metrics.isScheduled) return false;
          break;
      }

      if (q) {
        const haystack = [
          product.name,
          ...getProductCategories(product),
          ...getProductBadges(product),
          ...(product.sizes || []),
        ]
          .filter(Boolean)
          .join(" ")
          .toLowerCase();
        if (!haystack.includes(q)) return false;
      }

      return true;
    });

    const sorted = [...list];
    sorted.sort((a, b) => {
      const pA = getProductPricing(a.product.price, a.product.salePrice).effectivePrice;
      const pB = getProductPricing(b.product.price, b.product.salePrice).effectivePrice;
      switch (sortBy) {
        case "name-asc":
          return (a.product.name || "").localeCompare(b.product.name || "", "vi");
        case "price-asc":
          return pA - pB;
        case "price-desc":
          return pB - pA;
        case "stock-asc":
          return a.metrics.totalStock - b.metrics.totalStock;
        default:
          return 0;
      }
    });
    return sorted;
  }, [enriched, selectedCategory, statusFilter, search, sortBy]);

  const groupedByCategory = useMemo(() => {
    const groups = new Map<string, typeof filtered>();
    for (const item of filtered) {
      const cats = getProductCategories(item.product);
      const targetCats =
        selectedCategory !== "Tất cả"
          ? [selectedCategory]
          : cats.length > 0
          ? cats
          : ["Chưa phân loại"];
      for (const cat of targetCats) {
        const arr = groups.get(cat) || [];
        arr.push(item);
        groups.set(cat, arr);
      }
    }
    return Array.from(groups.entries()).sort((a, b) => a[0].localeCompare(b[0], "vi"));
  }, [filtered, selectedCategory]);

  const toggleCategoryCollapse = (cat: string) => {
    setCollapsedCategories((prev) => ({ ...prev, [cat]: !prev[cat] }));
  };

  const renderPrice = (p: ProductDto) => {
    const pricing = getProductPricing(p.price, p.salePrice);
    if (pricing.hasSale) {
      return (
        <div className="flex items-center gap-1.5 flex-wrap">
          <span style={{ fontFamily: "'Playfair Display', serif" }} className="text-red-600 font-bold text-sm">
            {fmt(pricing.effectivePrice)}
          </span>
          <span className="text-xs text-muted-foreground line-through">{fmt(pricing.originalPrice)}</span>
          <span className="text-[11px] font-semibold bg-red-100 text-red-700 px-1.5 py-0.5 rounded">
            -{pricing.discountPercent}%
          </span>
        </div>
      );
    }
    return (
      <span style={{ fontFamily: "'Playfair Display', serif" }} className="text-accent font-bold text-sm">
        {fmt(pricing.originalPrice)}
      </span>
    );
  };

  const renderProductCard = (p: ProductDto, m: ProductMetrics) => {
    const stockEntries = Object.entries(p.stock || {});
    const imageCount = p.images?.length || (p.image ? 1 : 0);
    const categories = getProductCategories(p);
    const badges = getProductBadges(p);

    return (
      <div
        key={p.id}
        className="bg-card border border-border rounded-xl p-3.5 flex gap-3.5 items-start hover:border-accent/50 transition-colors shadow-xs"
      >
        <div className="w-16 h-20 rounded-lg overflow-hidden bg-muted shrink-0 relative border border-border/60">
          <ProductImageSlideshow
            image={p.image}
            images={p.images}
            alt={p.name}
            className="w-full h-full"
            showIndicators={false}
          />
          {imageCount > 1 && (
            <span className="absolute bottom-1 right-1 bg-black/65 text-white text-[10px] px-1.5 py-0.5 rounded inline-flex items-center gap-0.5">
              <Images size={9} /> {imageCount}
            </span>
          )}
        </div>

        <div className="flex-1 min-w-0 space-y-2">
          <div className="flex items-start justify-between gap-2">
            <div className="min-w-0">
              <div className="flex items-center gap-1.5 flex-wrap">
                <span className={`text-[11px] font-medium px-2 py-0.5 rounded-full inline-flex items-center gap-1 ${m.statusTone}`}>
                  {m.isDraft ? (
                    <EyeOff size={10} />
                  ) : m.isScheduled ? (
                    <Clock size={10} />
                  ) : m.isLowStock || m.isOutOfStock ? (
                    <AlertTriangle size={10} />
                  ) : (
                    <CheckCircle size={10} />
                  )}
                  {m.statusLabel}
                </span>
                {badges.map((badgeLabel) => (
                  <span
                    key={badgeLabel}
                    className="text-[10px] font-medium px-2 py-0.5 rounded-full bg-accent/15 text-accent"
                  >
                    {badgeLabel}
                  </span>
                ))}
              </div>
              <h3 className="font-semibold text-sm mt-1 truncate" title={p.name}>
                {p.name}
              </h3>
              {categories.length > 0 && (
                <div className="flex flex-wrap gap-1 mt-1">
                  {categories.map((catLabel) => (
                    <span
                      key={catLabel}
                      className="text-[10px] px-1.5 py-0.5 rounded bg-muted text-muted-foreground font-medium"
                    >
                      {catLabel}
                    </span>
                  ))}
                </div>
              )}
            </div>

            <div className="flex items-center gap-1 shrink-0">
              <button
                type="button"
                onClick={() => handleEdit(p)}
                title="Chỉnh sửa sản phẩm"
                aria-label={`Chỉnh sửa ${p.name}`}
                className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted transition-colors"
              >
                <Edit size={14} />
              </button>
              <button
                type="button"
                onClick={() => setProductToDelete(p.id)}
                disabled={isDeleting}
                title="Xóa sản phẩm"
                aria-label={`Xóa ${p.name}`}
                className="p-1.5 rounded-lg text-muted-foreground hover:text-destructive hover:bg-red-50 transition-colors"
              >
                <Trash2 size={14} />
              </button>
            </div>
          </div>

          <div className="flex items-center justify-between gap-2 flex-wrap">
            {renderPrice(p)}
            <span className="text-xs font-medium">
              Tổng kho:{" "}
              <strong className={m.totalStock === 0 ? "text-red-600" : "text-foreground"}>
                {m.totalStock}
              </strong>
            </span>
          </div>

          {stockEntries.length > 0 && (
            <div className="flex flex-wrap gap-1 pt-1 border-t border-border/60">
              {stockEntries.slice(0, 6).map(([variant, qty]) => {
                const nQty = Number(qty) || 0;
                const chipClass =
                  nQty <= 0
                    ? "bg-red-50 text-red-700 border-red-200"
                    : nQty <= 5
                    ? "bg-amber-50 text-amber-800 border-amber-200"
                    : "bg-muted/60 text-muted-foreground border-border";
                return (
                  <span
                    key={variant}
                    className={`text-[11px] px-1.5 py-0.5 rounded border font-mono ${chipClass}`}
                  >
                    {variant}: {nQty}
                  </span>
                );
              })}
              {stockEntries.length > 6 && (
                <span className="text-[11px] px-1.5 py-0.5 text-muted-foreground">
                  +{stockEntries.length - 6} biến thể
                </span>
              )}
            </div>
          )}
        </div>
      </div>
    );
  };

  return (
    <div className="space-y-4">
      <div className="sticky top-0 z-20 -mx-5 -mt-5 px-5 py-3.5 sticky-glass border-b border-border flex items-center justify-between gap-3 flex-wrap">
        <div>
          <h1 className="text-xl font-bold">Quản lý Sản phẩm & Danh mục</h1>
          <p className="text-xs text-muted-foreground">
            Đồng bộ trực tiếp toàn bộ sản phẩm hiển thị trên cửa hàng theo từng danh mục & tồn kho
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => navigate("/admin/inventory")}
            className="flex items-center gap-1.5 bg-card border border-border text-foreground text-xs font-medium px-3 py-2 rounded-lg hover:border-accent transition-colors"
          >
            <Boxes size={14} className="text-accent" /> Điều chỉnh kho
          </button>
          <button
            type="button"
            onClick={handleAddNew}
            className="flex items-center gap-1.5 bg-primary text-primary-foreground text-xs font-medium px-3.5 py-2 rounded-lg hover:opacity-90 transition-opacity"
          >
            <Plus size={14} /> Thêm sản phẩm
          </button>
        </div>
      </div>

      {/* KPI Quick Filters */}
      <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3">
        {[
          { key: "all" as StatusFilter, label: "Tổng sản phẩm", value: summary.total, sub: `${summary.totalUnits} sản phẩm trong kho` },
          { key: "active" as StatusFilter, label: "Đang mở bán", value: summary.active, sub: "Hiển thị & còn hàng" },
          { key: "low-stock" as StatusFilter, label: "Cần nhập thêm", value: summary.attention, sub: "Có biến thể ≤ 5 hoặc hết" },
          { key: "on-sale" as StatusFilter, label: "Đang giảm giá", value: summary.onSale, sub: "Có giá khuyến mãi" },
          { key: "draft" as StatusFilter, label: "Nháp / Chờ mở bán", value: summary.draftOrScheduled, sub: "Chưa bán công khai" },
        ].map((card) => {
          const active = statusFilter === card.key;
          return (
            <button
              key={card.key}
              type="button"
              onClick={() => setStatusFilter(card.key)}
              className={`text-left p-3.5 rounded-xl border transition-all ${
                active
                  ? "bg-primary/5 border-accent shadow-xs"
                  : "bg-card border-border hover:border-primary/40"
              }`}
            >
              <p className="text-xs text-muted-foreground">{card.label}</p>
              <p className="text-xl font-bold mt-0.5">{card.value}</p>
              <p className="text-[11px] text-muted-foreground mt-0.5 truncate">{card.sub}</p>
            </button>
          );
        })}
      </div>

      {/* Category & Filter Bar */}
      <div className="bg-card border border-border rounded-xl p-3.5 space-y-3">
        <div className="flex flex-wrap items-center gap-2.5">
          <div className="relative flex-1 min-w-[200px]">
            <Search size={14} className="absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground" />
            <input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Tìm theo tên, chất liệu, màu, size..."
              className="w-full text-xs pl-9 pr-3 py-2 bg-input-background border border-border rounded-lg focus:outline-none focus:ring-2 focus:ring-accent/30"
            />
          </div>

          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value as StatusFilter)}
            aria-label="Lọc trạng thái"
            className="text-xs px-3 py-2 bg-input-background border border-border rounded-lg"
          >
            <option value="all">Tất cả trạng thái</option>
            <option value="active">Đang bán</option>
            <option value="low-stock">Sắp hết / Có SKU ≤ 5</option>
            <option value="out-of-stock">Hết hàng (0)</option>
            <option value="on-sale">Đang giảm giá</option>
            <option value="draft">Bản nháp / Chờ mở bán</option>
          </select>

          <select
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as SortOption)}
            aria-label="Sắp xếp"
            className="text-xs px-3 py-2 bg-input-background border border-border rounded-lg"
          >
            <option value="newest">Mới nhất</option>
            <option value="name-asc">Tên A → Z</option>
            <option value="price-asc">Giá thấp → cao</option>
            <option value="price-desc">Giá cao → thấp</option>
            <option value="stock-asc">Tồn kho thấp → cao</option>
          </select>

          <div className="flex items-center bg-muted p-0.5 rounded-lg border border-border">
            <button
              type="button"
              onClick={() => setViewMode("grouped")}
              className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md text-xs font-medium transition-colors ${
                viewMode === "grouped" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground"
              }`}
            >
              <LayoutGrid size={13} /> Theo danh mục
            </button>
            <button
              type="button"
              onClick={() => setViewMode("table")}
              className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-md text-xs font-medium transition-colors ${
                viewMode === "table" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground"
              }`}
            >
              <List size={13} /> Dạng bảng
            </button>
          </div>
        </div>

        <div className="flex items-center gap-1.5 overflow-x-auto pb-0.5">
          <button
            type="button"
            onClick={() => setSelectedCategory("Tất cả")}
            className={`px-3 py-1 rounded-full text-xs font-medium whitespace-nowrap border transition-colors ${
              selectedCategory === "Tất cả"
                ? "bg-primary text-primary-foreground border-primary"
                : "bg-background text-muted-foreground border-border hover:text-foreground"
            }`}
          >
            Tất cả ({products.length})
          </button>
          {categoryCounts.map(([cat, count]) => (
            <button
              key={cat}
              type="button"
              onClick={() => setSelectedCategory(cat)}
              className={`px-3 py-1 rounded-full text-xs font-medium whitespace-nowrap border transition-colors ${
                selectedCategory === cat
                  ? "bg-primary text-primary-foreground border-primary"
                  : "bg-background text-muted-foreground border-border hover:text-foreground"
              }`}
            >
              {cat} ({count})
            </button>
          ))}
        </div>
      </div>

      {/* Content */}
      {loading ? (
        <div className="flex justify-center items-center py-14">
          <Loader2 className="animate-spin text-primary" />
        </div>
      ) : error ? (
        <div className="bg-card border border-destructive/30 rounded-xl p-8 text-center space-y-3">
          <p className="text-sm font-medium text-destructive">
            Không thể tải danh sách sản phẩm ({error.message || "Lỗi kết nối"}).
          </p>
          <button
            type="button"
            onClick={() => refetch()}
            className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-primary text-primary-foreground text-xs font-medium hover:opacity-90"
          >
            <RefreshCw size={13} /> Thử tải lại
          </button>
        </div>
      ) : filtered.length === 0 ? (
        <div className="bg-card border border-border rounded-xl p-10 text-center space-y-2">
          <p className="text-sm font-semibold">
            {products.length === 0 ? "Chưa có sản phẩm nào" : "Không có sản phẩm khớp bộ lọc"}
          </p>
          <p className="text-xs text-muted-foreground">
            {products.length === 0
              ? "Hãy thêm sản phẩm đầu tiên để hiển thị trên cửa hàng."
              : "Thử xóa từ khóa hoặc đặt lại bộ lọc danh mục/trạng thái."}
          </p>
          {products.length > 0 && (
            <button
              type="button"
              onClick={() => {
                setSearch("");
                setSelectedCategory("Tất cả");
                setStatusFilter("all");
              }}
              className="mt-2 px-4 py-1.5 rounded-lg border border-border text-xs font-medium hover:border-accent"
            >
              Đặt lại bộ lọc
            </button>
          )}
        </div>
      ) : viewMode === "grouped" ? (
        <div className="space-y-4">
          {groupedByCategory.map(([cat, items]) => {
            const isCollapsed = Boolean(collapsedCategories[cat]);
            const catStock = items.reduce((sum, i) => sum + i.metrics.totalStock, 0);
            const catAttention = items.filter((i) => i.metrics.isLowStock || i.metrics.isOutOfStock).length;

            return (
              <section key={cat} className="bg-card/60 border border-border rounded-xl overflow-hidden">
                <button
                  type="button"
                  onClick={() => toggleCategoryCollapse(cat)}
                  className="w-full px-4 py-3 bg-muted/40 border-b border-border flex items-center justify-between gap-3 hover:bg-muted/70 transition-colors"
                >
                  <div className="flex items-center gap-2">
                    {isCollapsed ? <ChevronRight size={16} /> : <ChevronDown size={16} />}
                    <Tag size={14} className="text-accent" />
                    <h2 className="font-semibold text-sm">{cat}</h2>
                    <span className="text-xs bg-card border border-border px-2 py-0.5 rounded-full font-medium">
                      {items.length} sản phẩm
                    </span>
                  </div>
                  <div className="flex items-center gap-3 text-xs text-muted-foreground">
                    {catAttention > 0 && (
                      <span className="text-amber-700 font-medium inline-flex items-center gap-1">
                        <AlertTriangle size={12} /> {catAttention} cần nhập
                      </span>
                    )}
                    <span>
                      Tồn kho: <strong className="text-foreground">{catStock}</strong>
                    </span>
                  </div>
                </button>

                {!isCollapsed && (
                  <div className="p-3.5 grid grid-cols-1 lg:grid-cols-2 gap-3">
                    {items.map(({ product, metrics }) => renderProductCard(product, metrics))}
                  </div>
                )}
              </section>
            );
          })}
        </div>
      ) : (
        <div className="bg-card border border-border rounded-xl overflow-x-auto">
          <table className="w-full text-xs">
            <thead className="bg-muted/50 text-muted-foreground border-b border-border">
              <tr>
                {["Sản phẩm", "Danh mục", "Giá bán", "Tồn kho & Biến thể", "Trạng thái", "Thao tác"].map((h) => (
                  <th key={h} className="px-4 py-3 text-left font-semibold whitespace-nowrap">
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {filtered.map(({ product: p, metrics: m }) => {
                const cats = getProductCategories(p);
                const badges = getProductBadges(p);
                return (
                <tr key={p.id} className="hover:bg-muted/30 transition-colors">
                  <td className="px-4 py-3">
                    <div className="flex items-center gap-3">
                      <img
                        src={p.image || "https://placehold.co/80x100?text=No+Image"}
                        alt={p.name}
                        className="w-10 h-12 rounded-md object-cover border border-border shrink-0"
                      />
                      <div className="min-w-0">
                        <p className="font-semibold text-sm text-foreground">{p.name}</p>
                        {badges.length > 0 && (
                          <div className="flex flex-wrap gap-1 mt-0.5">
                            {badges.map((b) => (
                              <span key={b} className="text-[10px] px-1.5 py-0.5 rounded-full bg-accent/15 text-accent font-medium">
                                {b}
                              </span>
                            ))}
                          </div>
                        )}
                      </div>
                    </div>
                  </td>
                  <td className="px-4 py-3 font-medium">
                    <div className="flex flex-wrap gap-1">
                      {cats.length > 0 ? (
                        cats.map((c) => (
                          <span key={c} className="px-2 py-0.5 rounded-md bg-muted text-foreground text-[11px]">
                            {c}
                          </span>
                        ))
                      ) : (
                        <span className="text-muted-foreground">Chưa phân loại</span>
                      )}
                    </div>
                  </td>
                  <td className="px-4 py-3 whitespace-nowrap">{renderPrice(p)}</td>
                  <td className="px-4 py-3">
                    <p className="font-medium">
                      Tổng: <strong>{m.totalStock}</strong>
                    </p>
                    <p className="text-muted-foreground">
                      Size: {sortSizes(p.sizes).join(", ") || "—"}
                      {m.lowVariants > 0 && (
                        <span className="text-amber-700 ml-1">({m.lowVariants} SKU ≤ 5)</span>
                      )}
                    </p>
                  </td>
                  <td className="px-4 py-3 whitespace-nowrap">
                    <span className={`text-[11px] font-medium px-2.5 py-1 rounded-full ${m.statusTone}`}>
                      {m.statusLabel}
                    </span>
                  </td>
                  <td className="px-4 py-3 whitespace-nowrap">
                    <div className="flex items-center gap-1">
                      <button
                        type="button"
                        onClick={() => handleEdit(p)}
                        className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-muted"
                        title="Sửa"
                      >
                        <Edit size={14} />
                      </button>
                      <button
                        type="button"
                        onClick={() => setProductToDelete(p.id)}
                        disabled={isDeleting}
                        className="p-1.5 rounded-lg text-muted-foreground hover:text-destructive hover:bg-red-50"
                        title="Xóa"
                      >
                        <Trash2 size={14} />
                      </button>
                    </div>
                  </td>
                </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      <ProductFormModal
        open={isModalOpen}
        onOpenChange={setIsModalOpen}
        product={editingProduct}
        onSuccess={() => refetch()}
      />

      <AlertDialog open={!!productToDelete} onOpenChange={(open) => !open && setProductToDelete(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Xóa sản phẩm này?</AlertDialogTitle>
            <AlertDialogDescription>
              Hành động này sẽ xóa sản phẩm khỏi danh sách. Bạn có chắc chắn muốn tiếp tục không?
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>Hủy</AlertDialogCancel>
            <AlertDialogAction
              onClick={confirmDelete}
              className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
            >
              Xác nhận xóa
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </div>
  );
}
