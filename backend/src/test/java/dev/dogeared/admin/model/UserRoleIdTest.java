package dev.dogeared.admin.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserRoleIdTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        UserRoleId id = new UserRoleId();
        assertNull(id.getEmail());
        assertNull(id.getRoleName());
    }

    @Test
    void all_args_constructor_populates_every_field() {
        UserRoleId id = new UserRoleId("a@example.com", "ADMIN");
        assertEquals("a@example.com", id.getEmail());
        assertEquals("ADMIN", id.getRoleName());
    }

    @Test
    void equals_isTrue_forSameReference() {
        UserRoleId id = new UserRoleId("a@example.com", "ADMIN");
        assertTrue(id.equals(id));
    }

    @Test
    void equals_isFalse_forNull() {
        UserRoleId id = new UserRoleId("a@example.com", "ADMIN");
        assertFalse(id.equals(null));
    }

    @Test
    void equals_isFalse_forDifferentType() {
        UserRoleId id = new UserRoleId("a@example.com", "ADMIN");
        assertFalse(id.equals("not-a-user-role-id"));
    }

    @Test
    void equals_isTrue_forSameEmailAndRoleName() {
        UserRoleId a = new UserRoleId("a@example.com", "ADMIN");
        UserRoleId b = new UserRoleId("a@example.com", "ADMIN");
        assertTrue(a.equals(b));
    }

    @Test
    void equals_isFalse_forDifferentEmail() {
        UserRoleId a = new UserRoleId("a@example.com", "ADMIN");
        UserRoleId b = new UserRoleId("b@example.com", "ADMIN");
        assertFalse(a.equals(b));
    }

    @Test
    void equals_isFalse_forDifferentRoleName() {
        UserRoleId a = new UserRoleId("a@example.com", "ADMIN");
        UserRoleId b = new UserRoleId("a@example.com", "VIEWER");
        assertFalse(a.equals(b));
    }

    @Test
    void equals_handlesNullFields() {
        UserRoleId a = new UserRoleId(null, null);
        UserRoleId b = new UserRoleId(null, null);
        assertTrue(a.equals(b));
    }

    @Test
    void hashCode_isConsistentWithEquals() {
        UserRoleId a = new UserRoleId("a@example.com", "ADMIN");
        UserRoleId b = new UserRoleId("a@example.com", "ADMIN");
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    void hashCode_handlesNullFields() {
        UserRoleId id = new UserRoleId(null, null);
        assertEquals(java.util.Objects.hash((Object) null, (Object) null), id.hashCode());
    }
}
