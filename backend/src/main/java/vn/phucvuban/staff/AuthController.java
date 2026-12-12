package vn.phucvuban.staff;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.phucvuban.web.ApiProblem;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {
    record Credentials(@NotBlank(message = "Nhập tên đăng nhập.") @Size(max = 50) String username,
                       @NotBlank(message = "Nhập mật khẩu.") @Size(max = 200) String password) { }
    record PasswordChange(@NotBlank @Size(max = 200) String current, @NotBlank @Size(max = 200) String replacement,
                          @NotBlank @Size(max = 200) String confirmation) { }
    record Token(String headerName, String token) { }

    private final StaffService staff;
    private final SessionActivity activity;
    private final HttpSessionSecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository csrfTokens;

    AuthController(StaffService staff, SessionActivity activity, HttpSessionSecurityContextRepository contexts,
                   HttpSessionCsrfTokenRepository csrfTokens) {
        this.staff = staff;
        this.activity = activity;
        this.contexts = contexts;
        this.csrfTokens = csrfTokens;
    }

    @GetMapping("/csrf")
    Token csrf(CsrfToken token) { return new Token(token.getHeaderName(), token.getToken()); }

    @GetMapping("/session")
    ResponseEntity<Employee> current(@AuthenticationPrincipal Employee actor) {
        return actor == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(actor);
    }

    @PostMapping("/login")
    Employee login(@Valid @RequestBody Credentials input, HttpServletRequest request, HttpServletResponse response) {
        var result = staff.login(input.username(), input.password());
        Employee actor = switch (result.status()) {
            case OK -> result.employee();
            case INVALID -> throw new ApiProblem(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Tên đăng nhập hoặc mật khẩu chưa đúng.");
            case TEMP_LOCK -> throw new ApiProblem(HttpStatus.TOO_MANY_REQUESTS, "TEMP_LOCK", "Tài khoản tạm khóa. Hãy thử lại sau khi hết 15 phút khóa.");
            case ADMIN_LOCK -> throw new ApiProblem(HttpStatus.FORBIDDEN, "ACCOUNT_LOCKED", "Tài khoản đang khóa. Hãy liên hệ quản lý.");
        };
        request.getSession();
        request.changeSessionId();
        activity.mark(request.getSession());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor, null, List.of(actor.authority())));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        csrfTokens.saveToken(null, request, response);
        return actor;
    }

    @PostMapping("/activity")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void userAction(HttpServletRequest request) { activity.mark(request.getSession(false)); }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void password(@AuthenticationPrincipal Employee actor, @Valid @RequestBody PasswordChange input) {
        staff.changePassword(actor, input.current(), input.replacement(), input.confirmation());
    }
}
