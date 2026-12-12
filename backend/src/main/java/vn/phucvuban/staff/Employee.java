package vn.phucvuban.staff;

import org.springframework.security.core.authority.SimpleGrantedAuthority;

public record Employee(long id, String username, String name, Role role) {
    SimpleGrantedAuthority authority() {
        return new SimpleGrantedAuthority("ROLE_" + role.name());
    }
}
