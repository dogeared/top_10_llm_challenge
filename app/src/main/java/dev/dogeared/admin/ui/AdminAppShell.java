package dev.dogeared.admin.ui;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.theme.aura.Aura;

/**
 * Pins the Vaadin theme for the {@code /admin} console.
 *
 * <p>Without an {@link AppShellConfigurator} Vaadin auto-loads Aura anyway, but warns on every
 * boot. Declaring it makes the choice explicit — and stops a future Vaadin default from silently
 * restyling the console.
 *
 * <p>This affects only Vaadin-rendered pages ({@code vaadin.url-mapping=/admin/*}); the public
 * challenge pages are server-rendered MVC and are untouched.
 */
@StyleSheet(Aura.STYLESHEET)
public class AdminAppShell implements AppShellConfigurator {
}
