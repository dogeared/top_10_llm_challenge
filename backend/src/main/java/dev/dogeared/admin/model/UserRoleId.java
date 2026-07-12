package dev.dogeared.admin.model;

import java.io.Serializable;
import java.util.Objects;

/**
 * Composite primary key for {@link UserRole} (email + role name).
 */
public class UserRoleId implements Serializable {

    private String email;
    private String roleName;

    public UserRoleId() {
    }

    public UserRoleId(String email, String roleName) {
        this.email = email;
        this.roleName = roleName;
    }

    public String getEmail() {
        return email;
    }

    public String getRoleName() {
        return roleName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UserRoleId that)) {
            return false;
        }
        return Objects.equals(email, that.email) && Objects.equals(roleName, that.roleName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(email, roleName);
    }
}
