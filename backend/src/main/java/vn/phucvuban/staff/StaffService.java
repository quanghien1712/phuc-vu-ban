package vn.phucvuban.staff;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.phucvuban.web.ApiProblem;

@Service
class StaffService {
    enum LoginStatus { OK, INVALID, TEMP_LOCK, ADMIN_LOCK }
    record LoginResult(LoginStatus status, Employee employee) { }

    private final StaffRepository staff;
    private final PasswordEncoder passwords;
    private final Clock clock;
    private final String unknownAccountHash;

    StaffService(StaffRepository staff, PasswordEncoder passwords, Clock clock) {
        this.staff = staff;
        this.passwords = passwords;
        this.clock = clock;
        this.unknownAccountHash = passwords.encode(UUID.randomUUID().toString());
    }

    // UC01 and NFR07. Failed attempts must commit before the HTTP error is returned.
    @Transactional
    LoginResult login(String username, String password) {
        Staff account = staff.lockByUsername(username.strip().toLowerCase(Locale.ROOT)).orElse(null);
        boolean matches = fitsBcrypt(password) && passwords.matches(password, account == null ? unknownAccountHash : account.hash);
        if (account == null) {
            return new LoginResult(LoginStatus.INVALID, null);
        }
        if (!"HOAT_DONG".equals(account.status)) {
            return new LoginResult(matches ? LoginStatus.ADMIN_LOCK : LoginStatus.INVALID, null);
        }
        Instant now = clock.instant();
        if (account.lockedUntil != null && now.isBefore(account.lockedUntil)) {
            return new LoginResult(LoginStatus.TEMP_LOCK, null);
        }
        account.lockedUntil = null;
        if (matches) {
            account.failed = 0;
            return new LoginResult(LoginStatus.OK, account.employee());
        }
        if (++account.failed == 5) {
            account.failed = 0;
            account.lockedUntil = now.plus(Duration.ofMinutes(15));
            return new LoginResult(LoginStatus.TEMP_LOCK, null);
        }
        return new LoginResult(LoginStatus.INVALID, null);
    }

    @Transactional
    void changePassword(Employee actor, String current, String replacement, String confirmation) {
        Staff account = staff.lockById(actor.id()).orElseThrow(() -> ApiProblem.missing("Không tìm thấy tài khoản."));
        if (!fitsBcrypt(current) || !passwords.matches(current, account.hash)) {
            throw ApiProblem.invalid("PASSWORD_MISMATCH", "Mật khẩu hiện tại chưa đúng.");
        }
        if (!replacement.equals(confirmation) || replacement.length() < 8 || !fitsBcrypt(replacement) || current.equals(replacement)) {
            throw ApiProblem.invalid("INVALID_NEW_PASSWORD", "Mật khẩu mới phải khác mật khẩu cũ, dài ít nhất 8 ký tự, tối đa 72 byte và khớp phần xác nhận.");
        }
        account.hash = passwords.encode(replacement);
    }

    static boolean fitsBcrypt(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @Transactional(readOnly=true)
    public boolean active(Employee actor) {
        return staff.findById(actor.id()).filter(account -> "HOAT_DONG".equals(account.status) && account.role==actor.role()).isPresent();
    }
}
