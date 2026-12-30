import { AdminReturns } from "./pages/AdminReturns";
import { MyReturnsPage } from "./pages/MyReturnsPage";

export const aftersalesAdminRoutes = [
  { path: "returns", element: <AdminReturns /> },
];

export const aftersalesCustomerRoutes = [
  { path: "returns", element: <MyReturnsPage /> },
];
