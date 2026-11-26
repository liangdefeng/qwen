package com.example.datamodel.ui;

import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.github.mvysny.kaributesting.v10.Routes;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.login.LoginForm;

class LoginViewTest {

	@BeforeEach
	void setUpVaadin() {
		MockVaadin.setup(new Routes(), UI::new);
	}

	@AfterEach
	void tearDownVaadin() {
		MockVaadin.tearDown();
	}

	@Test
	void postsToTheSpringSecurityLoginProcessingUrl() {
		UI.getCurrent().add(new LoginView());

		LoginForm form = _get(LoginForm.class);
		// Must match the URL VaadinSecurityConfigurer.loginView registers for this route, or the
		// form submits somewhere Spring Security is not listening.
		assertThat(form.getAction()).isEqualTo("login");
	}

}
