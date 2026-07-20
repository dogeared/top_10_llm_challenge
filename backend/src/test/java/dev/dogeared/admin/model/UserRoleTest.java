package dev.dogeared.admin.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserRoleTest {

    @Test
    void all_args_constructor_populates_every_field() {
        UserRole role = new UserRole("a@example.com", "ADMIN");
        assertEquals("a@example.com", role.getEmail());
        assertEquals("ADMIN", role.getRoleName());
    }

    @Test
    void setters_update_each_field() {
        UserRole role = new UserRole("a@example.com", "ADMIN");
        role.setEmail("b@example.com");
        role.setRoleName("VIEWER");
        assertEquals("b@example.com", role.getEmail());
        assertEquals("VIEWER", role.getRoleName());
    }
}
