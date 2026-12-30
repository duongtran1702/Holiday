import { useState, useEffect } from "react";
import { useForm } from "react-hook-form";
import { Loader2, Upload, Plus, Trash2, X } from "lucide-react";
import { toast } from "sonner";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogFooter,
  DialogDescription,
} from "../../../core/components/ui/overlay/Dialog";
import { Button } from "../../../core/components/ui/forms/Button";
import { Input } from "../../../core/components/ui/forms/Input";
import { Label } from "../../../core/components/ui/forms/Label";
import {
  CreateProductDto,
  ProductDto,
  SizeChartDto,
  STANDARD_BADGES,
  STANDARD_CATEGORIES,
  STANDARD_SIZES,
  getProductBadges,
  getProductCategories,
  getProductPricing,
  productService,
  sortSizes,
} from "../services/productService";
import { normalizeProductImages } from "../../../core/components/common/ProductImageSlideshow";

interface ProductFormModalProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  product?: ProductDto | null;
  onSuccess: () => void;
}

const PRESET_SIZES = ["S", "M", "L", "XL", "XS", "XXL", "Free Size"];

function buildStockBySize(product: ProductDto): { sizes: string[]; stock: Record<string, number> } {
  const bySize: Record<string, number> = {};
  Object.entries(product.stock || {}).forEach(([rawKey, qty]) => {
    const size = rawKey.includes("-") ? rawKey.split("-")[0].trim() : rawKey.trim();
    if (!size) return;
    bySize[size] = (bySize[size] || 0) + (Number(qty) || 0);
  });
  const mergedSizes = sortSizes([
    ...(product.sizes || []),
    ...Object.keys(bySize),
  ]);
  const sizes = mergedSizes.length > 0 ? mergedSizes : [...STANDARD_SIZES];
  const stock: Record<string, number> = {};
  sizes.forEach((s) => {
    stock[s] = bySize[s] ?? 0;
  });
  return { sizes, stock };
}

function defaultSizeStock(): Record<string, number> {
  return { S: 10, M: 10, L: 10, XL: 10 };
}

export function ProductFormModal({ open, onOpenChange, product, onSuccess }: ProductFormModalProps) {
  const isEdit = !!product;
  const { register, handleSubmit, reset, watch, setValue } = useForm<CreateProductDto>({
    defaultValues: {
      name: "",
      category: "Áo",
      categories: ["Áo"],
      price: 0,
      salePrice: null,
      rating: 5,
      reviews: 0,
      image: "",
      badge: "",
      badges: [],
      availableFrom: "",
      colors: [],
      sizes: [...STANDARD_SIZES],
      stock: defaultSizeStock(),
    },
  });

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isUploading, setIsUploading] = useState(false);
  const [imageUrlInput, setImageUrlInput] = useState("");
  const [categoryInput, setCategoryInput] = useState("");
  const [badgeInput, setBadgeInput] = useState("");
  const [sizeCharts, setSizeCharts] = useState<SizeChartDto[]>([]);

  const watchCategories = watch("categories") || [];
  const watchBadges = watch("badges") || [];
  const watchSizes = watch("sizes") || [];
  const watchStock = watch("stock") || {};
  const watchImages = watch("images") || [];
  const watchPrice = watch("price");
  const watchSalePrice = watch("salePrice");
  const pricingPreview = getProductPricing(Number(watchPrice), watchSalePrice === null || watchSalePrice === undefined || Number.isNaN(Number(watchSalePrice)) ? null : Number(watchSalePrice));

  useEffect(() => {
    if (!open) return;
    if (product) {
      const initialImages = normalizeProductImages(product.image, product.images);
      const { sizes, stock } = buildStockBySize(product);
      const initialCategories = getProductCategories(product);
      const initialBadges = getProductBadges(product);
      reset({
        name: product.name,
        category: initialCategories.join(", "),
        categories: initialCategories,
        price: product.price,
        salePrice: product.salePrice ?? null,
        rating: product.rating,
        reviews: product.reviews,
        image: initialImages[0] || "",
        images: initialImages,
        badge: initialBadges.join(", "),
        badges: initialBadges,
        status: product.status || "ACTIVE",
        availableFrom: product.availableFrom ? product.availableFrom.slice(0, 16) : "",
        colors: [],
        sizes,
        stock,
      });
      setImageUrlInput("");
      setCategoryInput("");
      setBadgeInput("");
      if (product.sizeCharts && product.sizeCharts.length > 0) {
        setSizeCharts(product.sizeCharts);
      } else {
        productService
          .getSizeChart(product.id)
          .then((res) => setSizeCharts(res.data || []))
          .catch(() => setSizeCharts([]));
      }
    } else {
      reset({
        name: "",
        category: "Áo",
        categories: ["Áo"],
        price: 0,
        salePrice: null,
        rating: 5,
        reviews: 0,
        image: "",
        images: [],
        badge: "",
        badges: [],
        status: "ACTIVE",
        availableFrom: "",
        colors: [],
        sizes: [...STANDARD_SIZES],
        stock: defaultSizeStock(),
      });
      setImageUrlInput("");
      setCategoryInput("");
      setBadgeInput("");
      setSizeCharts([]);
    }
  }, [open, product, reset]);

  const syncImagesList = (next: string[]) => {
    const cleaned = normalizeProductImages(undefined, next);
    setValue("images", cleaned);
    setValue("image", cleaned[0] || "");
  };

  const handleUploadImage = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(e.target.files || []);
    if (files.length === 0) return;
    try {
      setIsUploading(true);
      const uploadedUrls: string[] = [];
      for (const file of files) {
        const res = await productService.uploadImage(file);
        if (res.mediaUrl) {
          uploadedUrls.push(res.mediaUrl);
        }
      }
      syncImagesList([...watchImages, ...uploadedUrls]);
      toast.success(`Đã tải lên ${uploadedUrls.length} ảnh`);
    } catch {
      toast.error("Tải ảnh thất bại");
    } finally {
      setIsUploading(false);
      e.target.value = "";
    }
  };

  const handleAddImageUrl = () => {
    const trimmed = imageUrlInput.trim();
    if (!trimmed) return;
    syncImagesList([...watchImages, trimmed]);
    setImageUrlInput("");
  };

  const handleSetPrimaryImage = (idx: number) => {
    if (idx <= 0 || idx >= watchImages.length) return;
    const chosen = watchImages[idx];
    const rest = watchImages.filter((_, i) => i !== idx);
    syncImagesList([chosen, ...rest]);
  };

  const handleRemoveImage = (idx: number) => {
    syncImagesList(watchImages.filter((_, i) => i !== idx));
  };

  const toggleSize = (s: string) => {
    if (watchSizes.includes(s)) {
      if (watchSizes.length === 1) {
        toast.info("Mỗi sản phẩm cần ít nhất 1 kích cỡ");
        return;
      }
      setValue("sizes", sortSizes(watchSizes.filter((size) => size !== s)));
    } else {
      setValue("sizes", sortSizes([...watchSizes, s]));
      if (watchStock[s] === undefined) {
        setValue("stock", { ...watchStock, [s]: 10 });
      }
    }
  };

  const applyStandardSizes = () => {
    const nextStock: Record<string, number> = {};
    STANDARD_SIZES.forEach((s) => {
      nextStock[s] = watchStock[s] ?? 10;
    });
    setValue("sizes", [...STANDARD_SIZES]);
    setValue("stock", nextStock);
  };

  const toggleTag = (field: "categories" | "badges", current: string[], tag: string) => {
    const trimmed = tag.trim();
    if (!trimmed) return;
    const exists = current.includes(trimmed);
    const next = exists ? current.filter((item) => item !== trimmed) : [...current, trimmed];
    setValue(field, next);
    setValue(field === "categories" ? "category" : "badge", next.join(", "));
  };

  const addCustomTag = (
    field: "categories" | "badges",
    current: string[],
    raw: string,
    clearInput: () => void
  ) => {
    const parts = raw.split(",").map((s) => s.trim()).filter(Boolean);
    if (parts.length === 0) return;
    const next = Array.from(new Set([...current, ...parts]));
    setValue(field, next);
    setValue(field === "categories" ? "category" : "badge", next.join(", "));
    clearInput();
  };

  const updateStock = (variant: string, qty: number) => {
    setValue("stock", { ...watchStock, [variant]: qty });
  };

  const addSizeChartRow = () => {
    const nextSize = watchSizes.find((s) => !sizeCharts.some((r) => r.size === s)) || "M";
    setSizeCharts((prev) => [
      ...prev,
      {
        size: nextSize,
        heightMin: 160,
        heightMax: 170,
        weightMin: 52,
        weightMax: 62,
        chestMin: null,
        chestMax: null,
        waistMin: null,
        waistMax: null,
        hipMin: null,
        hipMax: null,
      },
    ]);
  };

  const updateChartField = (idx: number, field: keyof SizeChartDto, value: string) => {
    setSizeCharts((prev) =>
      prev.map((row, i) =>
        i === idx
          ? {
              ...row,
              [field]: field === "size" ? value : value === "" ? null : Number(value),
            }
          : row
      )
    );
  };

  const onSubmit = async (data: CreateProductDto) => {
    const parsedSale =
      data.salePrice !== null && data.salePrice !== undefined && !Number.isNaN(Number(data.salePrice)) && String(data.salePrice).trim() !== ""
        ? Number(data.salePrice)
        : null;
    if (parsedSale !== null) {
      if (parsedSale <= 0) {
        toast.error("Giá sale phải lớn hơn 0");
        return;
      }
      if (parsedSale >= Number(data.price)) {
        toast.error("Giá sale phải nhỏ hơn giá gốc");
        return;
      }
    }
    setIsSubmitting(true);
    try {
      const cleanCharts = sizeCharts.filter((r) => r.size?.trim());
      const cleanImages = normalizeProductImages(data.image, watchImages);
      const activeSizes = watchSizes.length > 0 ? sortSizes(watchSizes) : [...STANDARD_SIZES];
      const cleanStock: Record<string, number> = {};
      activeSizes.forEach((s) => {
        cleanStock[s] = Math.max(0, Number(watchStock[s]) || 0);
      });

      const cleanCategories = Array.from(new Set(watchCategories.map((c) => c.trim()).filter(Boolean)));
      const cleanBadges = Array.from(new Set(watchBadges.map((b) => b.trim()).filter(Boolean)));

      const payload: CreateProductDto = {
        ...data,
        category: cleanCategories.join(", "),
        categories: cleanCategories,
        badge: cleanBadges.join(", "),
        badges: cleanBadges,
        material: undefined,
        colors: [],
        sizes: activeSizes,
        stock: cleanStock,
        image: cleanImages[0] || "",
        images: cleanImages,
        salePrice: parsedSale,
        availableFrom: data.availableFrom ? `${data.availableFrom}:00` : undefined,
        sizeCharts: cleanCharts.length > 0 ? cleanCharts : undefined,
      };
      let savedProduct: ProductDto | undefined;
      if (isEdit && product) {
        const res = await productService.updateProduct(product.id, payload);
        savedProduct = res.data;
        toast.success("Cập nhật sản phẩm thành công");
      } else {
        const res = await productService.createProduct(payload);
        savedProduct = res.data;
        toast.success("Thêm sản phẩm thành công");
      }
      if (savedProduct?.id && cleanCharts.length > 0) {
        await productService.upsertSizeChart(savedProduct.id, cleanCharts);
      }
      onSuccess();
      onOpenChange(false);
    } catch {
      toast.error(isEdit ? "Cập nhật thất bại" : "Thêm thất bại");
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-3xl max-h-[90vh] flex flex-col p-0 gap-0 overflow-hidden">
        <DialogHeader className="p-6 pb-4 shrink-0 border-b sticky top-0 bg-card z-10">
          <DialogTitle>{isEdit ? "Chỉnh sửa sản phẩm" : "Thêm sản phẩm mới"}</DialogTitle>
          <DialogDescription>
            Điền thông tin mẫu sản phẩm, tồn kho theo size (S, M, L, XL), lịch mở bán và bảng size.
          </DialogDescription>
        </DialogHeader>

        <form onSubmit={handleSubmit(onSubmit)} className="flex flex-col flex-1 overflow-hidden">
          <div className="flex-1 overflow-y-auto p-6 space-y-5">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div className="space-y-2 sm:col-span-2">
                <Label>Tên sản phẩm *</Label>
                <Input {...register("name", { required: true })} placeholder="Ví dụ: Áo Polo Classic" />
              </div>
              <div className="space-y-2">
                <Label>Giá gốc (VNĐ) *</Label>
                <Input type="number" {...register("price", { required: true, valueAsNumber: true })} />
              </div>
              <div className="space-y-2">
                <Label>
                  Giá sale (VNĐ, tùy chọn)
                  {pricingPreview.hasSale && (
                    <span className="ml-2 text-xs font-semibold text-red-600">
                      -{pricingPreview.discountPercent}%
                    </span>
                  )}
                </Label>
                <Input
                  type="number"
                  placeholder="Để trống nếu không giảm giá"
                  {...register("salePrice", {
                    setValueAs: (v) => (v === "" || v === null || v === undefined ? null : Number(v)),
                  })}
                />
              </div>
              <div className="space-y-2">
                <Label>Trạng thái hiển thị</Label>
                <select
                  {...register("status")}
                  className="flex h-9 w-full rounded-md border border-input bg-transparent px-3 py-1 text-sm shadow-xs focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring"
                >
                  <option value="ACTIVE">Đang bán (ACTIVE)</option>
                  <option value="DRAFT">Tạm ẩn / Nháp (DRAFT)</option>
                </select>
              </div>
              <div className="space-y-2">
                <Label>Mở bán từ (Drop / Pre-order)</Label>
                <Input type="datetime-local" {...register("availableFrom")} />
              </div>

              <div className="space-y-2 sm:col-span-2 border-t pt-3">
                <div className="flex items-center justify-between">
                  <Label>Danh mục ({watchCategories.length})</Label>
                  <span className="text-[11px] text-muted-foreground">Có thể chọn hoặc thêm nhiều danh mục</span>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {Array.from(new Set([...STANDARD_CATEGORIES, ...watchCategories])).map((cat) => {
                    const selected = watchCategories.includes(cat);
                    return (
                      <Button
                        key={cat}
                        type="button"
                        variant={selected ? "default" : "outline"}
                        size="sm"
                        className="h-7 px-2.5 text-xs gap-1"
                        onClick={() => toggleTag("categories", watchCategories, cat)}
                      >
                        {cat}
                        {selected && <X size={11} />}
                      </Button>
                    );
                  })}
                </div>
                <div className="flex gap-2">
                  <Input
                    value={categoryInput}
                    onChange={(e) => setCategoryInput(e.target.value)}
                    placeholder="Thêm danh mục mới (nhiều danh mục cách bằng dấu phẩy)..."
                    onKeyDown={(e) => {
                      if (e.key === "Enter") {
                        e.preventDefault();
                        addCustomTag("categories", watchCategories, categoryInput, () => setCategoryInput(""));
                      }
                    }}
                  />
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => addCustomTag("categories", watchCategories, categoryInput, () => setCategoryInput(""))}
                  >
                    Thêm
                  </Button>
                </div>
              </div>

              <div className="space-y-2 sm:col-span-2">
                <div className="flex items-center justify-between">
                  <Label>Nhãn nổi bật ({watchBadges.length})</Label>
                  <span className="text-[11px] text-muted-foreground">Có thể gắn nhiều nhãn (VD: Mới, Bán chạy)</span>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {Array.from(new Set([...STANDARD_BADGES, ...watchBadges])).map((b) => {
                    const selected = watchBadges.includes(b);
                    return (
                      <Button
                        key={b}
                        type="button"
                        variant={selected ? "default" : "outline"}
                        size="sm"
                        className="h-7 px-2.5 text-xs gap-1"
                        onClick={() => toggleTag("badges", watchBadges, b)}
                      >
                        {b}
                        {selected && <X size={11} />}
                      </Button>
                    );
                  })}
                </div>
                <div className="flex gap-2">
                  <Input
                    value={badgeInput}
                    onChange={(e) => setBadgeInput(e.target.value)}
                    placeholder="Thêm nhãn mới (VD: Limited, Hot Deal)..."
                    onKeyDown={(e) => {
                      if (e.key === "Enter") {
                        e.preventDefault();
                        addCustomTag("badges", watchBadges, badgeInput, () => setBadgeInput(""));
                      }
                    }}
                  />
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => addCustomTag("badges", watchBadges, badgeInput, () => setBadgeInput(""))}
                  >
                    Thêm
                  </Button>
                </div>
              </div>
            </div>

            <div className="space-y-2">
              <div className="flex items-center justify-between">
                <Label>Ảnh sản phẩm ({watchImages.length})</Label>
                <span className="text-[11px] text-muted-foreground">Có thể thêm nhiều ảnh để tự động chuyển ảnh trên trang cửa hàng</span>
              </div>
              <div className="flex items-center gap-2">
                <Button type="button" variant="outline" className="relative shrink-0" disabled={isUploading}>
                  {isUploading ? <Loader2 className="animate-spin w-4 h-4 mr-2" /> : <Upload className="w-4 h-4 mr-2" />}
                  Chọn nhiều ảnh
                  <input type="file" accept="image/*" multiple className="absolute inset-0 opacity-0 cursor-pointer" onChange={handleUploadImage} />
                </Button>
                <Input
                  value={imageUrlInput}
                  onChange={(e) => setImageUrlInput(e.target.value)}
                  placeholder="Hoặc dán URL ảnh rồi bấm Thêm..."
                  className="flex-1"
                  onKeyDown={(e) => {
                    if (e.key === "Enter") {
                      e.preventDefault();
                      handleAddImageUrl();
                    }
                  }}
                />
                <Button type="button" variant="secondary" onClick={handleAddImageUrl}>
                  Thêm URL
                </Button>
              </div>
              {watchImages.length > 0 && (
                <div className="grid grid-cols-3 sm:grid-cols-5 gap-2.5 pt-2">
                  {watchImages.map((src, idx) => (
                    <div key={`${src}-${idx}`} className="relative group rounded-lg overflow-hidden border border-border bg-muted aspect-[3/4]">
                      <img src={src} alt={`Ảnh ${idx + 1}`} className="w-full h-full object-cover" />
                      {idx === 0 ? (
                        <span className="absolute top-1 left-1 bg-primary text-primary-foreground text-[10px] font-semibold px-1.5 py-0.5 rounded">
                          Ảnh chính
                        </span>
                      ) : (
                        <button
                          type="button"
                          onClick={() => handleSetPrimaryImage(idx)}
                          className="absolute top-1 left-1 bg-black/70 text-white text-[10px] px-1.5 py-0.5 rounded opacity-0 group-hover:opacity-100 transition-opacity"
                        >
                          Đặt chính
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() => handleRemoveImage(idx)}
                        aria-label="Xóa ảnh"
                        className="absolute top-1 right-1 bg-destructive text-white p-1 rounded-full opacity-0 group-hover:opacity-100 transition-opacity"
                      >
                        <Trash2 size={11} />
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <div className="space-y-4 border-t pt-4">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <div>
                  <h3 className="font-semibold text-sm">Kích cỡ & Tồn kho theo mẫu</h3>
                  <p className="text-xs text-muted-foreground">Mỗi sản phẩm là 1 mẫu theo ảnh, mặc định sẵn bộ size S – M – L – XL.</p>
                </div>
                <Button type="button" size="sm" variant="outline" onClick={applyStandardSizes}>
                  Đặt chuẩn S – M – L – XL
                </Button>
              </div>

              <div className="flex flex-wrap gap-2">
                {PRESET_SIZES.map((size) => (
                  <Button
                    key={size}
                    type="button"
                    variant={watchSizes.includes(size) ? "default" : "outline"}
                    size="sm"
                    className="h-8"
                    onClick={() => toggleSize(size)}
                  >
                    {size}
                  </Button>
                ))}
              </div>

              {watchSizes.length > 0 && (
                <div className="p-4 border rounded-lg bg-muted/30">
                  <h4 className="text-xs font-semibold uppercase text-muted-foreground mb-3">
                    Số lượng tồn kho theo Size
                  </h4>
                  <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
                    {sortSizes(watchSizes).map((size) => (
                      <div key={size} className="flex items-center gap-2 justify-between bg-card border border-border rounded-lg px-3 py-2">
                        <span className="text-xs font-semibold">Size {size}</span>
                        <Input
                          type="number"
                          min={0}
                          className="w-20 text-right h-8"
                          value={watchStock[size] ?? 0}
                          onChange={(e) => updateStock(size, Math.max(0, parseInt(e.target.value, 10) || 0))}
                        />
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>

            <div className="space-y-3 border-t pt-4">
              <div className="flex items-center justify-between">
                <div>
                  <h3 className="font-semibold text-sm">Bảng size chi tiết</h3>
                  <p className="text-xs text-muted-foreground">Thiết lập ngưỡng chiều cao (cm) và cân nặng (kg) theo từng size.</p>
                </div>
                <Button type="button" size="sm" variant="outline" onClick={addSizeChartRow}>
                  <Plus size={14} className="mr-1" /> Thêm dòng size
                </Button>
              </div>
              {sizeCharts.length > 0 && (
                <div className="space-y-2">
                  {sizeCharts.map((row, idx) => (
                    <div key={`${row.size}-${idx}`} className="grid grid-cols-6 gap-2 items-center p-2 border rounded-lg bg-muted/20 text-xs">
                      <Input
                        value={row.size}
                        onChange={(e) => updateChartField(idx, "size", e.target.value)}
                        placeholder="Size"
                        className="h-8 font-semibold"
                      />
                      <Input
                        type="number"
                        value={row.heightMin ?? ""}
                        onChange={(e) => updateChartField(idx, "heightMin", e.target.value)}
                        placeholder="Cao min"
                        className="h-8"
                      />
                      <Input
                        type="number"
                        value={row.heightMax ?? ""}
                        onChange={(e) => updateChartField(idx, "heightMax", e.target.value)}
                        placeholder="Cao max"
                        className="h-8"
                      />
                      <Input
                        type="number"
                        value={row.weightMin ?? ""}
                        onChange={(e) => updateChartField(idx, "weightMin", e.target.value)}
                        placeholder="Nặng min"
                        className="h-8"
                      />
                      <Input
                        type="number"
                        value={row.weightMax ?? ""}
                        onChange={(e) => updateChartField(idx, "weightMax", e.target.value)}
                        placeholder="Nặng max"
                        className="h-8"
                      />
                      <button
                        type="button"
                        onClick={() => setSizeCharts((prev) => prev.filter((_, i) => i !== idx))}
                        className="p-1.5 text-destructive hover:bg-destructive/10 rounded justify-self-center"
                        aria-label="Xóa dòng size"
                      >
                        <Trash2 size={14} />
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>

          <DialogFooter className="p-5 border-t shrink-0 bg-card sticky bottom-0">
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
              Hủy
            </Button>
            <Button type="submit" disabled={isSubmitting}>
              {isSubmitting && <Loader2 className="w-4 h-4 mr-2 animate-spin" />}
              {isEdit ? "Lưu thay đổi" : "Thêm sản phẩm"}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
