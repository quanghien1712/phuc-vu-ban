package vn.phucvuban.service;

import java.time.Instant;
import java.util.List;
import vn.phucvuban.service.ServiceData.*;

final class ServiceViews {
    private ServiceViews() { }

    record FloorTable(String id, String area, String areaName, int seats, TableState state, String mainTable,
                      Long orderId, Integer guests, int ready, boolean checkedIn, Integer bookedGuests, Instant arrival) { }
    record MenuItem(String id, String category, String categoryName, String name, String unit, long price,
                    boolean available) { }
    record OrderView(long id, String tableId, int guests, Instant openedAt, OrderState state, TableState tableState,
                     List<LineView> lines) { }
    record LineView(long id, long orderId, String tableId, String dishId, String name, int quantity, long unitPrice,
                    String note, LineState state, Instant addedAt, Instant startedAt, Instant completedAt, Instant deliveredAt, String area,
                    boolean pendingCancellation) { }
    record BatchLine(long id, String dishId, String name, int quantity, long unitPrice, String note) { }
    record BatchWarning(String dishId, String message) { }
    record BatchResult(List<BatchLine> lines, List<BatchWarning> warnings) { }
    record KitchenSlip(java.util.UUID id, BatchResult result) { }
    record ActionResult(long id, LineState applied, Instant occurredAt, LineState current) { }
    record BillLine(long lineId, String name, int quantity, long unitPrice, long amount) { }
    record BillView(long id, long orderId, String tableId, int guests, InvoiceState state, List<BillLine> lines,
                    long subtotal, long serviceFee, long discount, long vat, long total, String revision,
                    Long cash, Instant paidAt, String cashier, Long transfer, String paymentMethod, Long replacementFor,
                    String taxId, String company, String address, String email) { }
    record PaidBill(BillView bill, long change) { }
    record BillSummary(long id, String tableId, long total, Instant paidAt, InvoiceState state) { }
}
