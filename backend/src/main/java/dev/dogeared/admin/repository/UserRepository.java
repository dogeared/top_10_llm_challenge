package dev.dogeared.admin.repository;

import dev.dogeared.admin.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, String> {
}
