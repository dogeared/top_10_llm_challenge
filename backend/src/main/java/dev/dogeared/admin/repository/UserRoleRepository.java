package dev.dogeared.admin.repository;

import dev.dogeared.admin.model.UserRole;
import dev.dogeared.admin.model.UserRoleId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserRoleRepository extends JpaRepository<UserRole, UserRoleId> {

    boolean existsByEmailIgnoreCaseAndRoleName(String email, String roleName);

    List<UserRole> findByRoleName(String roleName);

    long deleteByEmailIgnoreCaseAndRoleName(String email, String roleName);
}
