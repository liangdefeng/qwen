package com.example.datamodel.ui;

import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.github.mvysny.kaributesting.v10.Routes;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;

/**
 * Browserless UI test. Karibu mocks the Vaadin session and UI so the view can be instantiated and
 * inspected in plain JUnit — which is what makes 100% coverage of the UI layer reachable without a
 * browser, a frontend build or a running server.
 */
class HomeViewTest {

	@BeforeEach
	void setUpVaadin() {
		MockVaadin.setup(new Routes(), UI::new);
	}

	@AfterEach
	void tearDownVaadin() {
		MockVaadin.tearDown();
	}

	@Test
	void showsTheConsoleTitleAndItsDescription() {
		UI.getCurrent().add(new HomeView());

		assertThat(_get(H1.class).getText()).isEqualTo("Data Model Console");
		assertThat(_get(Paragraph.class).getText()).contains("same REST API");
	}

}
