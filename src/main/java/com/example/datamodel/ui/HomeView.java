package com.example.datamodel.ui;

import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Route;

/**
 * Landing page of the Vaadin Flow console. Pure server-side Java: no JavaScript, no client-side
 * framework, no template files.
 */
@Route("")
public class HomeView extends VerticalLayout {

	public HomeView() {
		add(new H1("Data Model Console"));
		add(new Paragraph("Manage categories, products, permissions, groups, roles and users. "
				+ "Every action on these pages is a call to the same REST API an external client "
				+ "would use."));
	}

}
