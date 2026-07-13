package dev.dogeared.admin.service;

import dev.dogeared.admin.model.Role;
import dev.dogeared.admin.model.User;
import dev.dogeared.admin.model.UserRole;
import dev.dogeared.admin.repository.RoleRepository;
import dev.dogeared.admin.repository.UserRepository;
import dev.dogeared.admin.repository.UserRoleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Admin RBAC operations backing the /admin console. The only role is
 * {@code admin:rw}; "admin" means the email holds that role. Emails are
 * normalized to lowercase and compared case-insensitively.
 */
@Service
public class AdminUserService {

    public static final String ADMIN_ROLE = "admin:rw";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;

    public AdminUserService(UserRepository userRepository,
                            RoleRepository roleRepository,
                            UserRoleRepository userRoleRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
    }

    @Transactional(readOnly = true)
    public boolean isAdmin(String email) {
        if (email == null || email.isBlank()) {
            return false;
        }
        return userRoleRepository.existsByEmailIgnoreCaseAndRoleName(normalize(email), ADMIN_ROLE);
    }

    /** All admins, as their {@link User} rows, ordered by email. */
    @Transactional(readOnly = true)
    public List<User> listAdmins() {
        List<String> emails = userRoleRepository.findByRoleName(ADMIN_ROLE).stream()
            .map(UserRole::getEmail)
            .toList();
        return userRepository.findAllById(emails).stream()
            .sorted(Comparator.comparing(User::getEmail))
            .toList();
    }

    /**
     * Grant {@code admin:rw} to an email, creating the user row if needed.
     * Idempotent. Returns true if a new grant was created.
     */
    @Transactional
    public boolean addAdmin(String email) {
        String normalized = requireEmail(email);
        if (userRoleRepository.existsByEmailIgnoreCaseAndRoleName(normalized, ADMIN_ROLE)) {
            return false;
        }
        roleRepository.findById(ADMIN_ROLE).orElseGet(() ->
            roleRepository.save(new Role(ADMIN_ROLE, "Full read/write access to the admin console")));
        if (!userRepository.existsById(normalized)) {
            User user = new User(normalized);
            user.setCreatedAt(Instant.now());
            userRepository.save(user);
        }
        userRoleRepository.save(new UserRole(normalized, ADMIN_ROLE));
        return true;
    }

    /** Revoke {@code admin:rw} from an email. Returns true if a grant was removed. */
    @Transactional
    public boolean removeAdmin(String email) {
        String normalized = requireEmail(email);
        return userRoleRepository.deleteByEmailIgnoreCaseAndRoleName(normalized, ADMIN_ROLE) > 0;
    }

    /**
     * Backfill identity (Snyk user id + name) on login. Best-effort: only touches
     * an existing user row, so it never resurrects a revoked admin.
     */
    @Transactional
    public void recordLogin(String email, String snykUserId, String name) {
        userRepository.findById(normalize(email)).ifPresent(user -> {
            user.setSnykUserId(snykUserId);
            if (name != null && !name.isBlank()) {
                user.setName(name);
            }
            userRepository.save(user);
        });
    }

    private static String requireEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("email is required");
        }
        return normalize(email);
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase();
    }
}
