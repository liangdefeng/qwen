package com.example.datamodel.ui;

import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.RouterLayout;
import com.vaadin.flow.router.RouterLink;

/**
 * Navigation shell for the model views. A plain {@code RouterLayout} rather than {@code AppLayout}:
 * there is no drawer or menu machinery to cover, and the views are few.
 */
public class MainLayout extends VerticalLayout implements RouterLayout {

	public MainLayout() {
		add(new H1("Data Model Console"));
		add(new HorizontalLayout(new RouterLink("Home", HomeView.class),
				new RouterLink("Categories", CategoryView.class)));
	}

}
