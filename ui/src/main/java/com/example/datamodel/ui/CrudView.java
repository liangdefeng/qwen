package com.example.datamodel.ui;

import java.util.function.Supplier;

import com.example.datamodel.ui.api.ApiCallException;
import com.example.datamodel.ui.api.ApiClient;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;

/**
 * The create/read/update/delete screen every model view is built from: a searchable grid plus a
 * toolbar, with create and edit sharing one dialog and delete asking for confirmation.
 *
 * <p>All data movement goes through {@link ApiClient}, so a view exercises the real REST API — its
 * validation, permission matrix and problem documents — rather than reaching into a service.
 *
 * <p>Two deliberate constraints keep this class coverable headlessly under the project's 100% gate:
 * subclasses declare columns with <em>method references</em> ({@code CategoryResponse::name}), which
 * compile to a direct method handle and so add no synthetic lambda for JaCoCo to demand a test for,
 * and row actions live on the toolbar rather than in a per-row {@code ComponentRenderer}, whose
 * lambda only runs when a real browser renders the row.
 */
public abstract class CrudView<T> extends VerticalLayout {

	private final ApiClient api;

	private final String path;

	private final Class<T> itemType;

	private final Grid<T> grid = new Grid<>();

	private final TextField search = new TextField();

	private final Button newButton = new Button("New");

	private final Button editButton = new Button("Edit");

	private final Button deleteButton = new Button("Delete");

	protected CrudView(ApiClient api, String path, Class<T> itemType, String heading) {
		this.api = api;
		this.path = path;
		this.itemType = itemType;

		this.search.setPlaceholder("Search");
		this.search.setClearButtonVisible(true);
		this.search.addValueChangeListener((event) -> refresh());

		this.newButton.addClickListener((event) -> openEditor(null));
		this.editButton.addClickListener((event) -> editSelected());
		this.deleteButton.addClickListener((event) -> confirmDelete());

		this.grid.setSelectionMode(Grid.SelectionMode.SINGLE);
		configureGrid(this.grid);

		add(new H2(heading), new HorizontalLayout(this.search, this.newButton, this.editButton, this.deleteButton),
				this.grid);
		refresh();
	}

	/** Adds the columns. Use method references, not lambdas — see the class comment. */
	protected abstract void configureGrid(Grid<T> grid);

	protected abstract Long idOf(T item);

	/** How the item is named in the delete confirmation. */
	protected abstract String describe(T item);

	/** Builds the form for creating (when {@code existing} is null) or replacing an item. */
	protected abstract Editor editorFor(T existing);

	/** A form plus how to turn its current field values into the request body to send. */
	protected record Editor(Component form, Supplier<Object> request) {
	}

	/** Reloads the grid. Public so a test can drive it without going through a listener. */
	public final void refresh() {
		try {
			this.grid.setItems(this.api.findAll(this.path, this.search.getValue(), this.itemType));
		}
		catch (ApiCallException ex) {
			// The API explains itself in a problem document; show that rather than a stack trace.
			Notification.show(ex.getMessage());
		}
	}

	private void openEditor(T existing) {
		Editor editor = editorFor(existing);
		Dialog dialog = new Dialog(editor.form());
		dialog.setHeaderTitle(existing == null ? "New" : "Edit " + describe(existing));
		Button save = new Button("Save");
		save.addClickListener((event) -> {
			try {
				if (existing == null) {
					this.api.create(this.path, editor.request().get(), this.itemType);
				}
				else {
					this.api.update(this.path, idOf(existing), editor.request().get(), this.itemType);
				}
				dialog.close();
				refresh();
			}
			catch (ApiCallException ex) {
				// Stay open: a 400 or 409 means the form is still wrong and its values are worth keeping.
				Notification.show(ex.getMessage());
			}
		});
		Button cancel = new Button("Cancel");
		cancel.addClickListener((event) -> dialog.close());
		// Buttons go in the dialog body, not its footer: the footer is not a Component parent, so
		// its children are invisible to a headless component-tree walk, which is how these are tested.
		dialog.add(new HorizontalLayout(cancel, save));
		dialog.open();
	}

	// Mirrors the guard in confirmDelete(). Without it, Edit with no selection passes null to
	// openEditor, which reads null as "create" - so the click would silently POST a new row
	// instead of updating one.
	private void editSelected() {
		T selected = this.grid.asSingleSelect().getValue();
		if (selected == null) {
			Notification.show("Select a row to edit.");
			return;
		}
		openEditor(selected);
	}

	private void confirmDelete() {
		T selected = this.grid.asSingleSelect().getValue();
		if (selected == null) {
			Notification.show("Select a row to delete.");
			return;
		}
		Dialog dialog = new Dialog();
		dialog.setHeaderTitle("Delete " + describe(selected));
		Button confirm = new Button("Delete");
		confirm.addClickListener((event) -> {
			try {
				this.api.delete(this.path, idOf(selected));
				dialog.close();
				refresh();
			}
			catch (ApiCallException ex) {
				Notification.show(ex.getMessage());
			}
		});
		Button cancel = new Button("Cancel");
		cancel.addClickListener((event) -> dialog.close());
		dialog.add(new HorizontalLayout(cancel, confirm));
		dialog.open();
	}

}
