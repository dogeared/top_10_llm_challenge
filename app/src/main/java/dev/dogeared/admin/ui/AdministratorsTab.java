package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.EmailField;
import dev.dogeared.admin.model.User;
import dev.dogeared.admin.service.AdminUserService;

/**
 * Administrators tab: list admins, add a new one by email, and remove others.
 * The current admin cannot remove themselves (the row's Remove button is disabled).
 */
public class AdministratorsTab extends VerticalLayout {

    private final AdminUserService adminUserService;
    private final String currentEmail;
    private final Grid<User> grid = new Grid<>(User.class, false);

    public AdministratorsTab(AdminUserService adminUserService, String currentEmail) {
        this.adminUserService = adminUserService;
        this.currentEmail = currentEmail == null ? "" : currentEmail;
        setSizeFull();
        setPadding(true);

        grid.addColumn(User::getEmail).setHeader("Email").setAutoWidth(true).setFlexGrow(1);
        grid.addColumn(u -> u.getName() == null ? "" : u.getName()).setHeader("Name").setAutoWidth(true);
        grid.addComponentColumn(this::removeButton).setHeader("").setAutoWidth(true).setFlexGrow(0);

        EmailField emailField = new EmailField();
        emailField.setPlaceholder("name@snyk.io");
        emailField.setClearButtonVisible(true);
        Button addButton = new Button("Add admin", e -> addAdmin(emailField));
        addButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        HorizontalLayout addBar = new HorizontalLayout(emailField, addButton);
        addBar.setAlignItems(Alignment.BASELINE);

        add(new Paragraph("Grant or revoke the admin:rw role."), addBar, grid);
        expand(grid);
        refresh();
    }

    private void addAdmin(EmailField emailField) {
        String email = emailField.getValue();
        if (email == null || email.isBlank()) {
            Notification.show("Enter an email address");
            return;
        }
        boolean added = adminUserService.addAdmin(email);
        emailField.clear();
        refresh();
        Notification.show(added ? "Added " + email.trim().toLowerCase()
                                : email.trim().toLowerCase() + " is already an admin");
    }

    private Button removeButton(User user) {
        Button button = new Button("Remove", e -> {
            adminUserService.removeAdmin(user.getEmail());
            refresh();
            Notification.show("Removed " + user.getEmail());
        });
        button.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
        if (user.getEmail().equalsIgnoreCase(currentEmail)) {
            button.setEnabled(false);
            button.setTooltipText("You can't remove yourself");
        }
        return button;
    }

    private void refresh() {
        grid.setItems(adminUserService.listAdmins());
    }
}
