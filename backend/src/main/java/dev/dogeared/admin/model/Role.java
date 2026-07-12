package dev.dogeared.admin.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * An admin RBAC role. Initially the only role is {@code admin:rw}.
 */
@Entity
@Table(name = "roles")
public class Role {

    @Id
    @Column(name = "name")
    private String name;

    @Column(name = "description")
    private String description;

    protected Role() {
    }

    public Role(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
