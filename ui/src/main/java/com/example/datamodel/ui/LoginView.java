package com.example.datamodel.ui;

import com.vaadin.flow.component.login.LoginForm;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

/**
 * Login page for the Vaadin UI.
 *
 * <p>{@code AnonymousAllowed} is Vaadin's marker that this route is reachable without
 * authentication — without it the navigation access control would bounce an anonymous caller here
 * and loop. The form posts to Spring Security's {@code /login} processing URL, which
 * {@code VaadinSecurityConfigurer.loginView} registers for this route.
 */
@Route("login")
@AnonymousAllowed
public class LoginView extends VerticalLayout {

	private final LoginForm loginForm = new LoginForm();

	public LoginView() {
		this.loginForm.setAction("login");
		this.loginForm.setForgotPasswordButtonVisible(false);
		setAlignItems(FlexComponent.Alignment.CENTER);
		setJustifyContentMode(FlexComponent.JustifyContentMode.CENTER);
		setSizeFull();
		add(this.loginForm);
	}

}
