interface PageControlsProps {
  page: number;
  totalPages: number;
  onPageChange: (nextPage: number) => void;
  variant?: "table" | "centered";
}

export function PageControls({ page, totalPages, onPageChange, variant = "table" }: PageControlsProps) {
  if (totalPages <= 1) return null;

  if (variant === "centered") {
    return (
      <div className="flex justify-center items-center gap-2 pt-4">
        <button
          type="button"
          disabled={page === 0}
          onClick={() => onPageChange(Math.max(0, page - 1))}
          className="px-3.5 py-1.5 text-xs border border-border rounded-lg bg-card hover:bg-muted disabled:opacity-40"
        >
          Trang trước
        </button>
        <span className="text-xs px-3 py-1.5 text-muted-foreground">
          Trang {page + 1} / {totalPages}
        </span>
        <button
          type="button"
          disabled={page + 1 >= totalPages}
          onClick={() => onPageChange(page + 1)}
          className="px-3.5 py-1.5 text-xs border border-border rounded-lg bg-card hover:bg-muted disabled:opacity-40"
        >
          Trang sau
        </button>
      </div>
    );
  }

  return (
    <div className="px-4 py-3 border-t border-border flex items-center justify-between text-xs">
      <span className="text-muted-foreground">
        Trang {page + 1} / {totalPages}
      </span>
      <div className="flex gap-2">
        <button
          type="button"
          disabled={page === 0}
          onClick={() => onPageChange(Math.max(0, page - 1))}
          className="px-3 py-1 rounded-lg border border-border hover:bg-muted disabled:opacity-40"
        >
          Trước
        </button>
        <button
          type="button"
          disabled={page + 1 >= totalPages}
          onClick={() => onPageChange(page + 1)}
          className="px-3 py-1 rounded-lg border border-border hover:bg-muted disabled:opacity-40"
        >
          Sau
        </button>
      </div>
    </div>
  );
}
