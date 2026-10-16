package dev.dogeared.admin.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.spring.security.AuthenticationContext;
import dev.dogeared.admin.service.AdminUserService;
import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.HerokuDomainService;
import dev.dogeared.admin.service.NetlifyDnsService;
import dev.dogeared.challenge.chatbot.ChatbotService;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.PrizeFunnelService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AdminView wires the tabs into a TabSheet and reads the signed-in principal for the header.
 * Constructed directly (no router/session), mirroring EventsTabTest: every collaborator is mocked,
 * and Notification is mocked statically since EventsTab's constructor path can reach it indirectly
 * through UI.getCurrent() plumbing the same way EventsTabTest guards against.
 */
class AdminViewTest {

    private AuthenticationContext authContext;
    private AdminUserService adminUserService;
    private EventService eventService;
    private ChatbotService chatbotService;
    private HerokuDomainService herokuDomains;
    private NetlifyDnsService netlifyDns;
    private BuildInfoService buildInfoService;
    private EGifterService eGifterService;
    private PrizeFunnelService prizeFunnelService;
    private MockedStatic<Notification> notifications;

    @BeforeEach
    void setUp() {
        notifications = mockStatic(Notification.class);
        UI.setCurrent(new UI());

        authContext = mock(AuthenticationContext.class);
        when(authContext.getPrincipalName()).thenReturn(Optional.of("admin@snyk.io"));

        adminUserService = mock(AdminUserService.class);
        when(adminUserService.listAdmins()).thenReturn(List.of());

        eventService = mock(EventService.class);
        when(eventService.listEventNames()).thenReturn(List.of());

        chatbotService = mock(ChatbotService.class);
        when(chatbotService.availableLevels()).thenReturn(5);

        buildInfoService = mock(BuildInfoService.class);
        when(buildInfoService.buildInfo()).thenReturn(BuildInfoFixtures.everything());

        eGifterService = mock(EGifterService.class);
        prizeFunnelService = mock(PrizeFunnelService.class);
        when(eGifterService.getPrizeBalances()).thenReturn(List.of());

        herokuDomains = mock(HerokuDomainService.class);
        when(herokuDomains.isConfigured()).thenReturn(true);
        when(herokuDomains.domainSuffix()).thenReturn("snykchallenge.io");
        when(herokuDomains.hostnameFor(anyString()))
            .thenAnswer(inv -> inv.getArgument(0, String.class) + ".snykchallenge.io");

        netlifyDns = mock(NetlifyDnsService.class);
        when(netlifyDns.isConfigured()).thenReturn(true);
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

    private AdminView newView() {
        return new AdminView(authContext, adminUserService, eventService, chatbotService,
            herokuDomains, netlifyDns, buildInfoService, eGifterService, prizeFunnelService);
    }

    @Test
    void showsWhoIsSignedIn() {
        AdminView view = newView();

        assertThat(findAll(view, H2.class).getFirst().getText()).isEqualTo("Snyk Challenge Admin");
        Span who = findAll(view, Span.class).getFirst();
        assertThat(who.getText()).isEqualTo("Signed in as admin@snyk.io");
    }

    @Test
    void fallsBackToABlankNameWhenThereIsNoPrincipal() {
        when(authContext.getPrincipalName()).thenReturn(Optional.empty());

        AdminView view = newView();

        Span who = findAll(view, Span.class).getFirst();
        assertThat(who.getText()).isEqualTo("Signed in as ");
    }

    @Test
    void logoutButton_delegatesToTheAuthenticationContext() {
        AdminView view = newView();

        Button logout = findAll(view, Button.class).stream()
            .filter(b -> "Log out".equals(b.getText()))
            .findFirst()
            .orElseThrow();
        logout.click();

        verify(authContext).logout();
    }

    @Test
    void wiresUpAllTabs() {
        AdminView view = newView();

        TabSheet tabs = findAll(view, TabSheet.class).getFirst();
        assertThat(tabs.getTabCount()).isEqualTo(4);
        assertThat(tabs.getTabAt(0)).extracting(Tab::getLabel).isEqualTo("Events");
        assertThat(tabs.getTabAt(1)).extracting(Tab::getLabel).isEqualTo("Administrators");
        assertThat(tabs.getTabAt(2)).extracting(Tab::getLabel).isEqualTo("Prize Balances");
        assertThat(tabs.getTabAt(3)).extracting(Tab::getLabel).isEqualTo("Funnel");
    }

    @Test
    void prizeBalances_areNotFetchedUntilTheTabIsSelected() {
        AdminView view = newView();
        verify(eGifterService, never()).getPrizeBalances();

        TabSheet tabs = findAll(view, TabSheet.class).getFirst();
        tabs.setSelectedTab(tabs.getTabAt(2));

        verify(eGifterService).getPrizeBalances();
    }
}
