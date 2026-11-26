package com.example.datamodel.ui;

import static com.github.mvysny.kaributesting.v10.LocatorJ._find;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.github.mvysny.kaributesting.v10.Routes;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.router.RouterLink;

class MainLayoutTest {

	@BeforeEach
	void setUpVaadin() {
		// The routes have to be registered, because a RouterLink resolves its href from the registry
		// at construction time and throws for a view it cannot find.
		MockVaadin.setup(new Routes().autoDiscoverViews("com.example.datamodel.ui"), UI::new);
	}

	@AfterEach
	void tearDownVaadin() {
		MockVaadin.tearDown();
	}

	@Test
	void offersNavigationToTheViews() {
		MainLayout layout = new MainLayout();
		UI.getCurrent().add(layout);

		// Scoped to the layout: MockVaadin navigates to the default route during setup, so HomeView
		// and its own H1 are already in the UI by the time this runs.
		assertThat(_find(layout, RouterLink.class)).extracting(RouterLink::getText)
			.containsExactly("Home", "Categories");
		assertThat(_find(layout, H1.class)).extracting(H1::getText).containsExactly("Data Model Console");
	}

}
