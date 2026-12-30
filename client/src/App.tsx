import { Navigate } from "react-router-dom";
import { atminSelector } from "./core/store/reduxHook";

export default function App() {
  const { isAuthenticated, userRole } = atminSelector((state) => state.auth);

  if (!isAuthenticated || !userRole) {
    return <Navigate to="/b2c" replace />;
  }

  const role = userRole.toLowerCase();

  if (role === "admin" || role === "staff") {
    return <Navigate to="/admin" replace />;
  }

  return <Navigate to="/b2c" replace />;
}
