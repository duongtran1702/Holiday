package atmin.modules.order.api;

public interface OrderReportingApi {
    DashboardOrderMetricsDto getDashboardOrderMetrics();
    OrderReturnBasisData getReturnBasisData(String orderId, String userId);
}
