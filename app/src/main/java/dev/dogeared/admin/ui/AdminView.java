package dev.dogeared.admin.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import dev.dogeared.admin.service.AdminUserService;
import dev.dogeared.admin.service.BuildInfoService;
import dev.dogeared.admin.service.HerokuDomainService;
import dev.dogeared.admin.service.NetlifyDnsService;
import dev.dogeared.challenge.chatbot.ChatbotService;
import dev.dogeared.service.EGifterService;
import dev.dogeared.service.EventService;
import dev.dogeared.service.PrizeFunnelService;
import jakarta.annotation.security.RolesAllowed;

/**
 * The hidden {@code /admin} console. Served at the root of the Vaadin url-mapping
 * ({@code /admin/*}); {@code @RolesAllowed("ADMIN")} gates it via Vaadin navigation
 * access control, and an unauthenticated hit is sent straight into the Snyk OAuth
 * flow by {@code AdminSecurityConfig}.
 */
@Route("")
@PageTitle("Snyk Challenge Admin")
@RolesAllowed("ADMIN")
public class AdminView extends VerticalLayout {

    public AdminView(AuthenticationContext authContext,
                     AdminUserService adminUserService,
                     EventService eventService,
                     ChatbotService chatbotService,
                     HerokuDomainService herokuDomains,
                     NetlifyDnsService netlifyDns,
                     BuildInfoService buildInfoService,
                     EGifterService eGifterService,
                     PrizeFunnelService prizeFunnelService) {
        setSizeFull();

        String currentEmail = authContext.getPrincipalName().orElse("");

        H2 title = new H2("Snyk Challenge Admin");
        Span who = new Span("Signed in as " + currentEmail);
        who.getStyle().set("color", "var(--lumo-secondary-text-color)");
        Button logout = new Button("Log out", e -> authContext.logout());

        HorizontalLayout header = new HorizontalLayout(title, who, logout);
        header.setWidthFull();
        header.setAlignItems(FlexComponent.Alignment.CENTER);
        header.expand(title);
        header.setPadding(true);

        TabSheet tabs = new TabSheet();
        tabs.setSizeFull();
        tabs.add("Events",
            new EventsTab(eventService, chatbotService, herokuDomains, netlifyDns, buildInfoService));
        tabs.add("Administrators", new AdministratorsTab(adminUserService, currentEmail));
        PrizeBalancesTab prizeBalances = new PrizeBalancesTab(eGifterService);
        Tab prizeBalancesTab = tabs.add("Prize Balances", prizeBalances);
        FunnelTab funnel = new FunnelTab(eventService, prizeFunnelService);
        Tab funnelTab = tabs.add("Funnel", funnel);
        tabs.addSelectedChangeListener(e -> {
            if (e.getSelectedTab() == prizeBalancesTab) {
                prizeBalances.loadIfNeeded();
            } else if (e.getSelectedTab() == funnelTab) {
                funnel.loadEvents();
            }
        });

        add(header, tabs);
        expand(tabs);
    }
}
