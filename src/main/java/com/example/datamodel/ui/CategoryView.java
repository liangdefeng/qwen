package com.example.datamodel.ui;

import java.util.Objects;

import com.example.datamodel.category.CategoryRequest;
import com.example.datamodel.category.CategoryResponse;
import com.example.datamodel.ui.api.ApiClient;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.Route;

import jakarta.annotation.security.RolesAllowed;

/**
 * Categories. Reaching it requires the {@code ADMIN} role: the API is called with the shared
 * {@code ui-service} account, so this annotation is what actually keeps a non-administrator out.
 */
@Route(value = "categories", layout = MainLayout.class)
@RolesAllowed("ADMIN")
public class CategoryView extends CrudView<CategoryResponse> {

	public CategoryView(ApiClient api) {
		super(api, "/api/categories", CategoryResponse.class, "Categories");
	}

	@Override
	protected void configureGrid(Grid<CategoryResponse> grid) {
		// Method references, not lambdas: they compile to a direct handle and so add no synthetic
		// method for the coverage gate to require a test for.
		grid.addColumn(CategoryResponse::id).setHeader("Id");
		grid.addColumn(CategoryResponse::name).setHeader("Name");
		grid.addColumn(CategoryResponse::description).setHeader("Description");
	}

	@Override
	protected Long idOf(CategoryResponse item) {
		return item.id();
	}

	@Override
	protected String describe(CategoryResponse item) {
		return item.name();
	}

	@Override
	protected Editor editorFor(CategoryResponse existing) {
		TextField name = new TextField("Name");
		name.setRequired(true);
		TextField description = new TextField("Description");
		if (existing != null) {
			name.setValue(existing.name());
			// A category may have no description, and TextField rejects null.
			description.setValue(Objects.toString(existing.description(), ""));
		}
		return new Editor(new VerticalLayout(name, description),
				() -> new CategoryRequest(name.getValue(), description.getValue()));
	}

}
