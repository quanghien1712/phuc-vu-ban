package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceData.*;
import static vn.phucvuban.service.ServiceEvents.Topic.*;
import static vn.phucvuban.service.ServiceViews.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import vn.phucvuban.staff.Employee;
import vn.phucvuban.web.ApiProblem;

@Service
class OrderService {
    record OpenTable(@Min(value = 1, message = "Số khách phải lớn hơn 0.") int guests) { }
    record DraftLine(@NotNull @Pattern(regexp = "[A-Z0-9]{1,12}") String dishId,
                     @Min(value = 1, message = "Số lượng món phải lớn hơn 0.") @Max(99) int quantity,
                     @Size(max = 255, message = "Ghi chú món tối đa 255 ký tự.") String note,
                     @JsonInclude(JsonInclude.Include.NON_NULL) @jakarta.validation.constraints.Positive Long replaces) { }
    record SendBatch(@NotNull(message = "Thiếu mã lượt gửi.") UUID id,
                     @NotNull @Size(min = 1, max = 40, message = "Một lượt gửi cần có từ 1 đến 40 dòng món.")
                     List<@NotNull @Valid DraftLine> lines) { }
    enum KitchenAction { START, FINISH }
    record KitchenCommand(@NotNull UUID id, @NotNull KitchenAction action) { }

    private final ServiceRepository repository;
    private final ServiceEvents events;
    private final ObjectMapper json;
    private final Clock clock;
    private final Reservations reservations;

    OrderService(ServiceRepository repository, ServiceEvents events, ObjectMapper json, Clock clock, Reservations reservations) {
        this.repository = repository;
        this.events = events;
        this.json = json;
        this.clock = clock;
        this.reservations = reservations;
    }

    @Transactional(readOnly = true)
    List<FloorTable> floor(boolean checkoutOnly) { return repository.floor(checkoutOnly); }

    @Transactional(readOnly = true)
    List<MenuItem> menu() { return repository.menu(); }

    @Transactional(readOnly=true)
    List<KitchenSlip> slips(long order, Employee actor) { return repository.kitchenSlips(order,actor.id()); }

    @Transactional(readOnly = true)
    List<LineView> kitchen(boolean history) { return repository.kitchen(history); }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    OrderView detail(long orderId) {
        DiningOrder order = repository.order(orderId, false);
        return view(order, repository.table(order.tableId).state, repository.lines(orderId));
    }

    // UC04, BR01, BR02.
    @Transactional
    OrderView open(String tableId, OpenTable input, Employee actor) {
        DiningTable table = repository.lockTable(tableId);
        if (!table.enabled || repository.hasOpenOrder(tableId)) {
            throw ApiProblem.conflict("TABLE_UNAVAILABLE", "Bàn này không còn trống để mở lượt phục vụ.");
        }
        var booking = reservations.readyToOpen(table);
        if (input.guests() > table.seats) {
            throw ApiProblem.invalid("CAPACITY", "Bàn chỉ có " + table.seats + " chỗ.");
        }
        DiningOrder order = new DiningOrder();
        order.tableId = tableId;
        order.bookingId = booking == null ? null : booking.id();
        order.guests = input.guests();
        order.openedAt = clock.instant();
        order.openedBy = actor.id();
        order.state = OrderState.DANG_MO;
        table.state = TableState.CO_KHACH;
        table.heldBooking = null;
        repository.persist(order);
        repository.audit(actor.id(), order.openedAt, "MO_BAN", "BAN", tableId);
        events.changed(FLOOR);
        return view(order, table.state, List.of());
    }

    // UC05 and NFR05. The order lock serializes duplicate requests before the result is looked up.
    @Transactional
    BatchResult send(long orderId, SendBatch command, Employee actor) {
        DiningOrder order = repository.order(orderId, true);
        JsonNode payload = json.valueToTree(command.lines());
        var previous = repository.batch(orderId, command.id());
        if (previous.isPresent()) {
            verifyReplay(previous.get(), actor, payload);
            return json.convertValue(previous.get().result(), BatchResult.class);
        }
        requireOpen(order);
        DiningTable table = repository.lockTable(order.tableId);
        requireOccupied(table);
        var dishCodes = command.lines().stream().map(DraftLine::dishId).distinct().toList();
        Map<String, MenuDish> menu = repository.availableCatalog(dishCodes).stream()
            .collect(Collectors.toMap(dish -> dish.id, Function.identity()));
        List<BatchLine> accepted = new ArrayList<>();
        List<BatchWarning> warnings = new ArrayList<>();
        Instant now = clock.instant();
        for (DraftLine input : command.lines()) {
            if(input.replaces()!=null) {
                var previousLine=repository.line(orderId,input.replaces());
                if(previousLine.state!=LineState.DA_HUY && previousLine.state!=LineState.MIEN_PHI && previousLine.state!=LineState.HET_MON) {
                    throw ApiProblem.conflict("REPLACEMENT_LINE","Chỉ thay món đã hủy, miễn phí hoặc hết món.");
                }
                if(repository.hasReplacement(previousLine.id)) throw ApiProblem.conflict("REPLACEMENT_EXISTS","Dòng món đã có món thay thế.");
            }
            MenuDish dish = menu.get(input.dishId());
            if (dish == null || dish.soldOut) {
                String name = dish == null ? input.dishId() : dish.name;
                warnings.add(new BatchWarning(input.dishId(), name + " hiện không thể gọi. Hãy trao đổi lại với khách."));
                continue;
            }
            DishLine line = new DishLine();
            line.orderId = orderId;
            line.dish = dish;
            line.quantity = input.quantity();
            line.unitPrice = dish.unitPrice;
            line.note = input.note() == null ? null : input.note().strip();
            line.state = LineState.CHO;
            line.addedBy = actor.id();
            line.addedAt = now;
            line.replaces = input.replaces();
            repository.persist(line);
            if(line.replaces!=null) repository.linkReplacement(line.replaces,line.id);
            accepted.add(new BatchLine(line.id, dish.id, dish.name, line.quantity, line.unitPrice.longValueExact(), line.note));
        }
        BatchResult result = new BatchResult(accepted, warnings);
        repository.saveBatch(orderId, command.id(), actor.id(), payload, result);
        if (!accepted.isEmpty()) events.changed(FLOOR, KITCHEN);
        return result;
    }

    // UC13. The stored result retains its original timestamp when the current state has advanced.
    @Transactional
    ActionResult cook(long orderId, long lineId, KitchenCommand command, Employee actor) {
        DiningOrder order = repository.order(orderId, true);
        JsonNode payload = json.valueToTree(Map.of("orderId", Long.toString(orderId), "lineId", Long.toString(lineId),
            "action", command.action()));
        var previous = repository.action(command.id());
        if (previous.isPresent()) verifyReplay(previous.get(), actor, payload);
        if (previous.isPresent()) {
            ActionResult original = json.convertValue(previous.get().result(), ActionResult.class);
            return new ActionResult(lineId, original.applied(), original.occurredAt(), repository.currentLineState(lineId));
        }
        DishLine line = repository.line(orderId, lineId);
        requireOpen(order);
        Instant now = clock.instant();
        switch (command.action()) {
            case START -> {
                expectLine(line, LineState.CHO, "Món này đã được xử lý. Hãy tải lại danh sách bếp.");
                line.startedAt = now;
                line.startedBy = actor.id();
                line.state = LineState.DANG_LAM;
            }
            case FINISH -> {
                expectLine(line, LineState.DANG_LAM, "Chỉ hoàn tất món đang làm.");
                line.completedAt = now;
                line.completedBy = actor.id();
                line.state = LineState.XONG;
            }
        }
        ActionResult result = new ActionResult(lineId, line.state, now, line.state);
        repository.saveAction(orderId, lineId, command.id(), actor.id(), payload, result);
        events.changed(KITCHEN, FLOOR);
        return result;
    }

    // UC09.
    @Transactional
    LineView deliver(long orderId, long lineId, Employee actor) {
        DiningOrder order = repository.order(orderId, true);
        DishLine line = repository.line(orderId, lineId);
        if (line.state == LineState.DA_PHUC_VU) return view(order, line);
        requireOpen(order);
        requireOccupied(repository.lockTable(order.tableId));
        expectLine(line, LineState.XONG, "Chỉ giao món bếp đã hoàn tất.");
        line.deliveredAt = clock.instant();
        line.deliveredBy = actor.id();
        line.state = LineState.DA_PHUC_VU;
        events.changed(KITCHEN, FLOOR);
        return view(order, line);
    }

    // UC10 and BR13.
    @Transactional
    OrderView requestPayment(long orderId, Employee actor) {
        DiningOrder order = repository.order(orderId, true);
        requireOpen(order);
        DiningTable table = repository.lockTable(order.tableId);
        List<DishLine> lines = repository.lines(orderId);
        if (lines.isEmpty()) throw ApiProblem.conflict("ORDER_EMPTY", "Order chưa có món để gửi yêu cầu thanh toán.");
        requireReadyToPay(lines);
        if (table.state == TableState.CHO_THANH_TOAN) return view(order, table.state, lines);
        requireOccupied(table);
        table.state = TableState.CHO_THANH_TOAN;
        repository.audit(actor.id(), clock.instant(), "YEU_CAU_THANH_TOAN", "ORDER", Long.toString(orderId));
        events.changed(FLOOR, CHECKOUT);
        return view(order, table.state, lines);
    }

    // UC11.
    @Transactional
    void clean(String tableId, Employee actor) {
        DiningTable table = repository.lockTable(tableId);
        if (table.state != TableState.DANG_DON) {
            throw ApiProblem.conflict("TABLE_NOT_CLEANING", "Chỉ báo đã dọn cho bàn Đang dọn.");
        }
        table.state = TableState.TRONG;
        repository.audit(actor.id(), clock.instant(), "DA_DON_BAN", "BAN", tableId);
        events.changed(FLOOR);
    }

    static void requireReadyToPay(List<DishLine> lines) {
        var blocked = lines.stream().filter(line -> line.state.blocksPayment())
            .map(line -> Map.of("id", line.id, "name", line.dish.name, "state", line.state)).toList();
        if (!blocked.isEmpty()) throw new ApiProblem(HttpStatus.CONFLICT, "DISHES_PENDING",
            "Còn món chưa phục vụ xong. Hãy kiểm tra danh sách món trước khi thanh toán.", Map.of("lines", blocked));
    }

    static void requireOpen(DiningOrder order) {
        if (order.state != OrderState.DANG_MO) {
            throw ApiProblem.conflict("ORDER_CLOSED", "Order đã đóng. Hãy tải lại trạng thái của bàn.");
        }
    }

    private static void requireOccupied(DiningTable table) {
        if (table.state != TableState.CO_KHACH) {
            throw ApiProblem.conflict("TABLE_NOT_IN_SERVICE", "Thao tác này cần bàn đang Có khách.");
        }
    }

    private static void expectLine(DishLine line, LineState state, String message) {
        if (line.state != state) throw ApiProblem.conflict("LINE_STATE_CHANGED", message);
    }

    private static void verifyReplay(ServiceRepository.Command previous, Employee actor, JsonNode payload) {
        if (previous.actor() != actor.id() || !previous.input().equals(payload)) {
            throw ApiProblem.conflict("COMMAND_CONFLICT", "Mã thao tác đã được dùng với nội dung hoặc người gửi khác.");
        }
    }

    private static OrderView view(DiningOrder order, TableState tableState, List<DishLine> lines) {
        return new OrderView(order.id, order.tableId, order.guests, order.openedAt, order.state, tableState,
            lines.stream().map(line -> view(order, line)).toList());
    }

    private static LineView view(DiningOrder order, DishLine line) {
        return new LineView(line.id, order.id, order.tableId, line.dish.id, line.dish.name, line.quantity,
            line.unitPrice.longValueExact(), line.note, line.state, line.addedAt, line.startedAt, line.completedAt, line.deliveredAt, null,false);
    }
}
