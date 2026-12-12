package vn.phucvuban.staff;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
class DemoData implements ApplicationRunner {
    private record Account(String username, String name, Role role) { }

    private final PasswordEncoder encoder;
    private final JdbcClient jdbc;
    private final JdbcTemplate template;
    private final String password;

    DemoData(PasswordEncoder encoder, JdbcClient jdbc, JdbcTemplate template, @Value("${app.demo.password:}") String password) {
        this.encoder = encoder;
        this.jdbc = jdbc;
        this.template = template;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (jdbc.sql("select exists (select 1 from nhan_vien)").query(Boolean.class).single()) return;
        if (password.length() < 8 || !StaffService.fitsBcrypt(password)) {
            throw new IllegalStateException("Set APP_DEMO_PASSWORD to a password of at least 8 characters and at most 72 UTF-8 bytes.");
        }
        List<Account> accounts = List.of(new Account("letan", "Lê Thanh Hà", Role.LE_TAN),
            new Account("phucvu", "Nguyễn Minh Anh", Role.PHUC_VU), new Account("bep", "Trần Hải", Role.BEP),
            new Account("thungan", "Phạm Thu Hà", Role.THU_NGAN), new Account("quanly", "Vũ Linh", Role.QUAN_LY));
        for (Account account : accounts) {
            jdbc.sql("insert into nhan_vien (ten_dang_nhap, ho_ten, ma_vai_tro, mat_khau_bam) values (:user, :name, :role, :hash)")
                .param("user", account.username()).param("name", account.name()).param("role", account.role().name())
                .param("hash", encoder.encode(password)).update();
        }
        var fixtures = new ResourceDatabasePopulator(new ClassPathResource("demo.sql"));
        fixtures.setSqlScriptEncoding("UTF-8");
        template.execute((ConnectionCallback<Void>) connection -> {
            fixtures.populate(connection);
            return null;
        });
    }
}
