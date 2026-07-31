package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.EmailField;
import com.vaadin.flow.dom.Element;
import dev.dogeared.admin.model.User;
import dev.dogeared.admin.service.AdminUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AdministratorsTab, like CurrencyDialog, keeps its fields as constructor-local variables rather
 * than exposing them, so this walks the element tree to find the EmailField/Button. The per-row
 * "Remove" button is built by a Grid ComponentRenderer lazily, per rendered row, so it isn't
 * reachable this way without a browser round-trip; its self-removal-guard logic is instead
 * exercised directly via the private {@code removeButton} factory method (reflection, no browser).
 */
class AdministratorsTabTest {

    private AdminUserService adminUserService;
    private MockedStatic<Notification> notifications;

    @BeforeEach
    void setUp() {
        notifications = mockStatic(Notification.class);
        UI.setCurrent(new UI());

        adminUserService = mock(AdminUserService.class);
        when(adminUserService.listAdmins()).thenReturn(List.of());
    }

    @AfterEach
    void tearDown() {
        notifications.close();
        UI.setCurrent(null);
    }

    private static <T extends Component> List<T> findAll(Component root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(root.getElement(), type, found);
        return found;
    }

    private static <T extends Component> void collect(Element element, Class<T> type, List<T> found) {
        element.getComponent().filter(type::isInstance).map(type::cast).ifPresent(found::add);
        element.getChildren().forEach(child -> collect(child, type, found));
    }

    private static EmailField emailField(AdministratorsTab tab) {
        return findAll(tab, EmailField.class).getFirst();
    }

    private static Button byText(Component root, String text) {
        return findAll(root, Button.class).stream()
            .filter(b -> text.equals(b.getText()))
            .findFirst()
            .orElseThrow(() -> new AssertionError("No button labelled '" + text + "'"));
    }

    @SuppressWarnings("unchecked")
    private static Grid<User> grid(AdministratorsTab tab) {
        return findAll(tab, Grid.class).getFirst();
    }

    /** Invokes the private per-row button factory directly -- see class javadoc. */
    private static Button removeButtonFor(AdministratorsTab tab, User user) throws Exception {
        Method m = AdministratorsTab.class.getDeclaredMethod("removeButton", User.class);
        m.setAccessible(true);
        return (Button) m.invoke(tab, user);
    }

    @Test
    void constructing_loadsTheAdminListIntoTheGrid() {
        User alice = new User("alice@snyk.io");
        when(adminUserService.listAdmins()).thenReturn(List.of(alice));

        AdministratorsTab tab = new AdministratorsTab(adminUserService, "alice@snyk.io");

        assertThat(grid(tab).getListDataView().getItems().toList()).containsExactly(alice);
    }

    @Test
    void addAdmin_withBlankEmail_showsANotificationAndDoesNotCallTheService() {
        AdministratorsTab tab = new AdministratorsTab(adminUserService, "me@snyk.io");

        byText(tab, "Add admin").click();

        notifications.verify(() -> Notification.show("Enter an email address"));
        verify(adminUserService, times(0)).addAdmin(anyString());
    }

    @Test
    void addAdmin_withAnEmail_grantsAndRefreshesTheGridAndClearsTheField() {
        when(adminUserService.addAdmin("bob@snyk.io")).thenReturn(true);
        AdministratorsTab tab = new AdministratorsTab(adminUserService, "me@snyk.io");

        EmailField email = emailField(tab);
        email.setValue("bob@snyk.io");
        byText(tab, "Add admin").click();

        verify(adminUserService).addAdmin("bob@snyk.io");
        // constructor calls listAdmins() once, addAdmin() triggers a second refresh
        verify(adminUserService, times(2)).listAdmins();
        assertThat(email.isEmpty()).isTrue();
        notifications.verify(() -> Notification.show("Added bob@snyk.io"));
    }

    @Test
    void addAdmin_whenAlreadyAnAdmin_showsTheAlreadyAdminMessage() {
        when(adminUserService.addAdmin("bob@snyk.io")).thenReturn(false);
        AdministratorsTab tab = new AdministratorsTab(adminUserService, "me@snyk.io");

        emailField(tab).setValue("bob@snyk.io");
        byText(tab, "Add admin").click();

        notifications.verify(() -> Notification.show("bob@snyk.io is already an admin"));
    }

    @Test
    void removeButton_forTheCurrentAdmin_isDisabledWithATooltip() throws Exception {
        AdministratorsTab tab = new AdministratorsTab(adminUserService, "Me@Snyk.io");

        Button remove = removeButtonFor(tab, new User("me@snyk.io"));   // case-insensitive match

        assertThat(remove.isEnabled()).isFalse();
        assertThat(remove.getTooltip().getText()).isEqualTo("You can't remove yourself");
    }

    @Test
    void removeButton_forAnotherAdmin_isEnabledAndRemovesOnClick() throws Exception {
        AdministratorsTab tab = new AdministratorsTab(adminUserService, "me@snyk.io");

        Button remove = removeButtonFor(tab, new User("bob@snyk.io"));
        assertThat(remove.isEnabled()).isTrue();

        remove.click();

        verify(adminUserService).removeAdmin("bob@snyk.io");
        notifications.verify(() -> Notification.show("Removed bob@snyk.io"));
    }
}
