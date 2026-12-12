package vn.phucvuban.service;

import java.math.*;
import java.time.*;
import java.util.Locale;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import vn.phucvuban.web.ApiProblem;
import static vn.phucvuban.service.ServiceData.*;

@Component
class Promotions {
    record Offer(long id, String code, String voucher, BigDecimal discount) { }
    private record Program(long id, String code, LocalDate from, LocalDate until, int guests, String type, BigDecimal value,
                           BigDecimal minimum, String hours, Integer limit, boolean once) { }
    private final JdbcClient sql;
    private final Clock clock;
    Promotions(JdbcClient sql, Clock clock) { this.sql=sql; this.clock=clock; }

    Offer byCode(String raw, DiningOrder order, BigDecimal subtotal, boolean lock) {
        String code = raw.strip().toUpperCase(Locale.ROOT);
        var voucher = sql.sql("select ma_khuyen_mai from voucher where ma_voucher=:code").param("code",code).query(Long.class).optional();
        long id = voucher.orElseGet(() -> sql.sql("select ma_khuyen_mai from khuyen_mai where ma_chuong_trinh=:code")
            .param("code",code).query(Long.class).optional().orElseThrow(() -> ApiProblem.invalid("UNKNOWN_PROMOTION","Mã ưu đãi không tồn tại.")));
        return evaluate(id,voucher.isPresent() ? code : null,order,subtotal,lock);
    }

    Offer evaluate(long id, String voucher, DiningOrder order, BigDecimal subtotal, boolean lock) {
        Program program = sql.sql("select * from khuyen_mai where ma_khuyen_mai=:id" + (lock ? " for update" : ""))
            .param("id",id).query((r,n)->new Program(r.getLong(1),r.getString(2),r.getObject(4,LocalDate.class),r.getObject(5,LocalDate.class),
                r.getInt(6),r.getString(7),r.getBigDecimal(8),r.getBigDecimal(9),r.getString(10),r.getObject(11,Integer.class),r.getBoolean(12)))
            .optional().orElseThrow(() -> ApiProblem.invalid("UNKNOWN_PROMOTION","Chương trình ưu đãi không còn hiệu lực."));
        LocalDate today = LocalDate.now(clock);
        if (today.isBefore(program.from()) || program.until()!=null && today.isAfter(program.until()) || order.guests<program.guests()
            || subtotal.compareTo(program.minimum())<0 || !during(program.hours(),LocalTime.now(clock))) {
            throw ApiProblem.invalid("PROMOTION_CONDITIONS","Hóa đơn chưa đủ điều kiện áp dụng ưu đãi.");
        }
        if (program.limit()!=null && uses(id,null)>=program.limit() || voucher!=null && uses(id,voucher)>0
            || voucher==null && program.once() && uses(id,null)>0) {
            throw ApiProblem.conflict("PROMOTION_USED","Mã ưu đãi đã hết lượt.");
        }
        BigDecimal value = program.type().equals("PHAN_TRAM") ? subtotal.multiply(program.value()).movePointLeft(2) : program.value();
        return new Offer(id,program.code(),voucher,value.setScale(0,RoundingMode.HALF_UP).min(subtotal));
    }

    private long uses(long program, String voucher) {
        return sql.sql("select count(*) from hoa_don where ma_khuyen_mai=:id and trang_thai='DA_THANH_TOAN'" + (voucher==null?"":" and ma_voucher=:voucher"))
            .param("id",program).params(voucher==null?java.util.Map.of():java.util.Map.of("voucher",voucher)).query(Long.class).single();
    }

    private static boolean during(String hours,LocalTime now) {
        if (hours==null || hours.isBlank()) return true;
        String[] parts=hours.split("-",2);
        if (parts.length!=2) return false;
        LocalTime start=LocalTime.parse(parts[0].strip()), end=LocalTime.parse(parts[1].strip());
        return !now.isBefore(start) && !now.isAfter(end);
    }
}
