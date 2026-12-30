import { AdminProducts } from "./pages/AdminProducts";
import { AdminInventory } from "./pages/AdminInventory";

export const productAdminRoutes = [
  { path: "products", element: <AdminProducts /> },
  { path: "inventory", element: <AdminInventory /> },
];
