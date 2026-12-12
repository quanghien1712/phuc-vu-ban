package vn.phucvuban;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@Import(ServiceFlowTest.RestaurantTime.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"app.demo.enabled=true", "app.demo.password=FlowTest-Only-2026"})
class ServiceFlowTest {
    @TestConfiguration
    static class RestaurantTime {
        @Bean @Primary Clock fixedClock() { return Clock.fixed(Instant.parse("2026-12-12T05:00:00Z"),ZoneId.of("Asia/Ho_Chi_Minh")); }
    }
    @Container
    static final PostgreSQLContainer<?> DATABASE = new PostgreSQLContainer<>("postgres:17");

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", DATABASE::getJdbcUrl);
        properties.add("spring.datasource.username", DATABASE::getUsername);
        properties.add("spring.datasource.password", DATABASE::getPassword);
    }

    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcClient jdbc;

    @Test
    void servesAndCollectsOnceWithSeparateSessionsAndConcurrentRetries() throws Exception {
        Client waiter = signIn("phucvu");
        Client cook = signIn("bep");
        Client cashier = signIn("thungan");
        Client secondCashier = signIn("thungan");
        assertThat(cashier.post("/tables/B01/open", Map.of("guests", 2)).status()).isEqualTo(403);

        var opening = parallel(() -> waiter.post("/tables/B01/open", Map.of("guests", 2)),
            () -> waiter.post("/tables/B01/open", Map.of("guests", 2)));
        assertThat(opening).extracting(Reply::status).containsExactlyInAnyOrder(201, 409);
        long id = opening.stream().filter(reply -> reply.status() == 201).findFirst().orElseThrow().body().path("id").asLong();
        String order = "/orders/" + id;

        String sendId = UUID.randomUUID().toString();
        var batch = Map.of("id", sendId, "lines", List.of(Map.of("dishId", "MN02", "quantity", 2, "note", "Không lạc"),
            Map.of("dishId", "MN07", "quantity", 1, "note", "")));
        var sends = parallel(() -> waiter.post(order + "/send", batch), () -> waiter.post(order + "/send", batch));
        assertThat(sends).extracting(Reply::status).containsOnly(200);
        JsonNode result = sends.getFirst().body();
        assertThat(sends.getLast().body()).isEqualTo(result);
        assertThat(result.path("warnings").size()).isEqualTo(1);
        assertThat(result.path("lines").size()).isEqualTo(1);
        assertThat(waiter.post(order + "/send", Map.of("id", sendId, "lines", List.of(Map.of("dishId", "MN02", "quantity", 1))))
            .body().path("code").asText()).isEqualTo("COMMAND_CONFLICT");

        long lineId = result.path("lines").get(0).path("id").asLong();
        String cooking = "/kitchen" + order + "/lines/" + lineId + "/cook";
        var start = Map.of("id", UUID.randomUUID().toString(), "action", "START");
        Reply started = cook.post(cooking, start);
        assertThat(started.status()).isEqualTo(200);
        assertThat(cook.post(cooking, Map.of("id", UUID.randomUUID().toString(), "action", "FINISH")).status()).isEqualTo(200);
        assertThat(waiter.post(order + "/request-payment", null).body().path("code").asText()).isEqualTo("DISHES_PENDING");
        assertThat(waiter.post(order + "/lines/" + lineId + "/deliver", null).status()).isEqualTo(200);
        JsonNode replayedStart = cook.post(cooking, start).body();
        assertThat(replayedStart.path("current").asText()).isEqualTo("DA_PHUC_VU");
        assertThat(replayedStart.path("occurredAt")).isEqualTo(started.body().path("occurredAt"));
        assertThat(waiter.post(order + "/request-payment", null).status()).isEqualTo(200);

        Reply quote = cashier.post(order + "/invoice", null);
        assertThat(quote.status()).isEqualTo(200);
        assertThat(quote.body().path("total").asLong()).isEqualTo(170100);
        long billId = quote.body().path("id").asLong();
        String collect = "/invoices/" + billId + "/collect-cash";
        assertThat(cashier.post(collect, Map.of("revision", "a".repeat(64), "tendered", 200000)).status()).isEqualTo(409);
        var cash = Map.of("revision", quote.body().path("revision").asText(), "tendered", 200000);
        var collections = parallel(() -> cashier.post(collect, cash), () -> secondCashier.post(collect, cash));
        assertThat(collections).extracting(Reply::status).containsExactlyInAnyOrder(200, 409);
        assertThat(collections.stream().filter(reply -> reply.status() == 200).findFirst().orElseThrow()
            .body().path("change").asLong()).isEqualTo(29900);
        assertThat(waiter.post(order + "/send", batch).body()).isEqualTo(result);
        assertThat(waiter.post("/tables/B01/clean", null).status()).isEqualTo(204);

        assertThat(jdbc.sql("select trang_thai from ban where ma_ban = 'B01'").query(String.class).single()).isEqualTo("TRONG");
        assertThat(jdbc.sql("select count(*) from chi_tiet_order where ma_order = :order").param("order", id).query(Long.class).single())
            .isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from hoa_don where ma_order = :order and tien_mat = tong_tien")
            .param("order", id).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void rejectsMissingCsrfAndLocksAfterFiveFailedLogins() {
        var client = new Client();
        assertThat(client.request("/auth/login", "POST", Map.of("username", "invalid", "password", "wrong"), null).status()).isEqualTo(403);
        for (int attempt = 1; attempt <= 4; attempt++) {
            assertThat(client.post("/auth/login", Map.of("username", "bep", "password", "wrong")).status()).isEqualTo(401);
        }
        assertThat(client.post("/auth/login", Map.of("username", "bep", "password", "wrong")).status()).isEqualTo(429);
        assertThat(client.post("/auth/login", Map.of("username", "bep", "password", "FlowTest-Only-2026")).status()).isEqualTo(429);
        assertThat(jdbc.sql("select so_lan_sai from nhan_vien where ten_dang_nhap = 'bep'").query(Integer.class).single()).isZero();
        jdbc.sql("update nhan_vien set khoa_den=null where ten_dang_nhap='bep'").update();
    }

    @Test
    void receptionistChecksInAndWaiterMovesAndMerges() {
        var desk=signIn("letan"); var waiter=signIn("phucvu");
        var form=Map.of("tableId","B11","name","Khách thử nghiệm","phone","0900000001","arrival","2026-12-12T12:15:00+07:00","guests",4);
        var candidates=desk.request("/reservations/options?at=2026-12-12T12%3A15%3A00%2B07%3A00&guests=4","GET",null,null);
        assertThat(candidates.status()).as(candidates.body().toString()).isEqualTo(200);
        var booking=desk.post("/reservations",form);
        assertThat(booking.status()).as(booking.body().toString()).isEqualTo(200);
        assertThat(desk.post("/reservations",form).status()).isEqualTo(409);
        assertThat(waiter.post("/tables/B11/open",Map.of("guests",4)).status()).isEqualTo(409);
        long ticket=booking.body().path("id").asLong();
        assertThat(desk.post("/reservations/"+ticket+"/check-in",null).body().path("state").asText()).isEqualTo("DA_CHECK_IN");
        var open=waiter.post("/tables/B11/open",Map.of("guests",4));
        assertThat(open.status()).as(open.body().toString()).isEqualTo(201);
        long id=open.body().path("id").asLong();
        String order="/orders/"+id;
        assertThat(waiter.post(order+"/move",Map.of("tableId","B07")).status()).isEqualTo(409);
        assertThat(waiter.post(order+"/move",Map.of("tableId","B03")).status()).isEqualTo(200);
        long other=waiter.post("/tables/B04/open",Map.of("guests",2)).body().path("id").asLong();
        assertThat(waiter.post(order+"/merge",Map.of("orders",List.of(other))).status()).isEqualTo(200);
        assertThat(jdbc.sql("select ma_ban_chinh from ban where ma_ban='B04'").query(String.class).single()).isEqualTo("B03");
        var request=waiter.post(order+"/close-request",Map.of("reason","Khách đổi ý trước khi gọi món","walkedOut",false));
        assertThat(request.status()).as(request.body().toString()).isEqualTo(200);
        assertThat(signIn("quanly").post("/requests/"+request.body().asLong()+"/decision",Map.of("approved",true,"reason","Đã đối chiếu" )).status()).isEqualTo(200);
        assertThat(jdbc.sql("select trang_thai from ban where ma_ban='B04'").query(String.class).single()).isEqualTo("DANG_DON");
    }

    @Test
    void appliesManagerDiscountAndCollectsMixedPaymentThenClosesShift() {
        var cashier=signIn("thungan"); var manager=signIn("quanly");
        long order=jdbc.sql("select ma_order from orders where ma_ban='B02'").query(Long.class).single();
        var quote=cashier.post("/orders/"+order+"/invoice",null);
        assertThat(quote.status()).as(quote.body().toString()).isEqualTo(200);
        String invoice="/invoices/"+quote.body().path("id").asLong();
        var discount=cashier.post(invoice+"/discount",Map.of("code","KM15"));
        assertThat(discount.status()).as(discount.body().toString()).isEqualTo(200);
        long request=discount.body().path("requestId").asLong();
        assertThat(request).isPositive();
        String path="/requests/"+request+"/decision";
        var decision=manager.post(path,Map.of("approved",true,"reason","Chương trình đã được kiểm tra"));
        assertThat(decision.status()).as(decision.body().toString()).isEqualTo(200);
        assertThat(manager.post(path,Map.of("approved",true,"reason","Gửi lại" )).status()).isEqualTo(409);
        var draft=cashier.request(invoice+"/draft","GET",null,null).body();
        assertThat(draft.path("discount").asLong()).isEqualTo(37500);
        var paid=cashier.post(invoice+"/collect",Map.of("revision",draft.path("revision").asText(),"tendered",160000,
            "transfer",100000,"confirmedTransfer",true,"taxId","0123456789","company","Demo","address","Địa chỉ giả","email","example@example.test"));
        assertThat(paid.status()).as(paid.body().toString()).isEqualTo(200);
        assertThat(paid.body().path("bill").path("paymentMethod").asText()).isEqualTo("KET_HOP");
        assertThat(paid.body().path("bill").path("total").asLong()).isEqualTo(243000);
        assertThat(paid.body().path("change").asLong()).isEqualTo(17000);
        var cancel=cashier.post(invoice+"/cancel-request",Map.of("reason","Cần sửa chứng từ"));
        assertThat(cancel.status()).as(cancel.body().toString()).isEqualTo(200);
        assertThat(manager.post("/requests/"+cancel.body().asLong()+"/decision",Map.of("approved",true,"reason","Đã kiểm tra phiếu" )).status()).isEqualTo(200);
        var replacement=cashier.post(invoice+"/replacement",null);
        assertThat(replacement.status()).as(replacement.body().toString()).isEqualTo(200);
        assertThat(cashier.post(invoice+"/replacement",null).body().path("id")).isEqualTo(replacement.body().path("id"));
        long cashierId=jdbc.sql("select ma_nhan_vien from nhan_vien where ten_dang_nhap='thungan'").query(Long.class).single();
        var period=Map.of("from","2026-12-12T10:00:00+07:00","to","2026-12-12T22:30:00+07:00","cashier",cashierId,"opening",100000,"counted",100000);
        var prepared=cashier.post("/shifts/prepare",period);
        assertThat(prepared.status()).as(prepared.body().toString()).isEqualTo(200);
        assertThat(cashier.post("/shifts",period).status()).isEqualTo(403);
        assertThat(manager.post("/shifts/preview",period).status()).isEqualTo(200);
        var shift=manager.post("/shifts",period);
        assertThat(shift.status()).as(shift.body().toString()).isEqualTo(200);
        assertThat(shift.body()).isEqualTo(prepared.body());
        assertThat(manager.request("/shifts","GET",null,null).body().get(0).path("canceled").size()).isEqualTo(1);
    }

    @Test
    void handlesPartialCancellationReplacementAndStock() {
        var waiter=signIn("phucvu"); var kitchen=signIn("bep"); var manager=signIn("quanly");
        var opened=waiter.post("/tables/B06/open",Map.of("guests",2));
        assertThat(opened.status()).isEqualTo(201);
        String order="/orders/"+opened.body().path("id").asLong();
        var sent=waiter.post(order+"/send",Map.of("id",UUID.randomUUID().toString(),"lines",List.of(Map.of("dishId","MN12","quantity",2))));
        long line=sent.body().path("lines").get(0).path("id").asLong();
        assertThat(kitchen.post("/kitchen"+order+"/lines/"+line+"/cook",Map.of("id",UUID.randomUUID().toString(),"action","START")).status()).isEqualTo(200);
        var command=Map.of("id",UUID.randomUUID().toString(),"quantity",1,"reason","Khách đổi một phần");
        var adjust=waiter.post(order+"/lines/"+line+"/adjust",command);
        assertThat(adjust.status()).as(adjust.body().toString()).isEqualTo(200);
        assertThat(waiter.post(order+"/lines/"+line+"/adjust",command).body()).isEqualTo(adjust.body());
        var kitchenView=kitchen.request("/kitchen","GET",null,null).body();
        assertThat(kitchenView).anyMatch(row->row.path("id").asLong()==line && row.path("pendingCancellation").asBoolean());
        var approved=manager.post("/requests/"+adjust.body().path("requestId").asLong()+"/decision",Map.of("approved",true,"reason","Đã đối chiếu với bếp"));
        assertThat(approved.status()).as(approved.body().toString()).isEqualTo(200);
        assertThat(waiter.post(order+"/send",Map.of("id",UUID.randomUUID().toString(),"lines",List.of(Map.of("dishId","MN16","quantity",1,"replaces",line)))).status()).isEqualTo(200);
        assertThat(kitchen.post("/stock/MN16",Map.of("soldOut",true,"reason","Đã dùng hết nguyên liệu")).status()).isEqualTo(200);
        assertThat(kitchen.request("/kitchen?history=true","GET",null,null).status()).isEqualTo(200);
        assertThat(kitchen.post("/stock/MN16",Map.of("soldOut",false)).status()).isEqualTo(200);
    }

    private Client signIn(String username) {
        var client = new Client();
        Reply result = client.post("/auth/login", Map.of("username", username, "password", "FlowTest-Only-2026"));
        assertThat(result.status()).as(result.body().toString()).isEqualTo(200);
        return client;
    }

    private static List<Reply> parallel(Supplier<Reply> first, Supplier<Reply> second) throws Exception {
        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var ready = new CountDownLatch(2);
            var left = threads.submit(() -> { ready.countDown(); ready.await(); return first.get(); });
            var right = threads.submit(() -> { ready.countDown(); ready.await(); return second.get(); });
            return List.of(left.get(), right.get());
        }
    }

    private record Reply(int status, JsonNode body) { }

    private class Client {
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
            .connectTimeout(Duration.ofSeconds(5)).build();

        Reply post(String route, Object body) {
            Reply csrf = request("/auth/csrf", "GET", null, null);
            assertThat(csrf.status()).isEqualTo(200);
            return request(route, "POST", body, csrf.body());
        }

        Reply request(String route, String method, Object body, JsonNode csrf) {
            try {
                var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + route)).timeout(Duration.ofSeconds(10));
                if (csrf != null) builder.header(csrf.path("headerName").asText(), csrf.path("token").asText());
                if (body != null) builder.header("Content-Type", "application/json");
                var request = builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() :
                    HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
                var response = http.send(request, HttpResponse.BodyHandlers.ofString());
                return new Reply(response.statusCode(), response.body().isBlank() ? json.nullNode() : json.readTree(response.body()));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            } catch (IOException error) { throw new IllegalStateException(error); }
        }
    }
}
