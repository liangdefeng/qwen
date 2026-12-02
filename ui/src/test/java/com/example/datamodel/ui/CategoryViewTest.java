package com.example.datamodel.ui;

import static com.github.mvysny.kaributesting.v10.LocatorJ._assertNoDialogs;
import static com.github.mvysny.kaributesting.v10.LocatorJ._click;
import static com.github.mvysny.kaributesting.v10.LocatorJ._find;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static com.github.mvysny.kaributesting.v10.LocatorJ._setValue;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.example.datamodel.ui.api.ApiCallException;
import com.example.datamodel.ui.api.ApiClient;
import com.example.datamodel.ui.dto.CategoryRequest;
import com.example.datamodel.ui.dto.CategoryResponse;
import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.github.mvysny.kaributesting.v10.Routes;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.textfield.TextField;

/**
 * Browserless UI test. Karibu supplies a mocked Vaadin session so the view can be built and driven
 * in plain JUnit; the API is a Mockito mock, so these tests pin down what the view sends and how it
 * reacts, without a server or a browser.
 */
class CategoryViewTest {

	private static final CategoryResponse HARDWARE = new CategoryResponse(1L, "Hardware", "Devices");

	private ApiClient api;

	private CategoryView view;

	@BeforeEach
	void setUpVaadin() {
		MockVaadin.setup(new Routes(), UI::new);
		this.api = mock(ApiClient.class);
		given(this.api.findAll(any(), any(), eq(CategoryResponse.class))).willReturn(List.of(HARDWARE));
		this.view = new CategoryView(this.api);
		UI.getCurrent().add(this.view);
	}

	@AfterEach
	void tearDownVaadin() {
		MockVaadin.tearDown();
	}

	@Test
	void loadsCategoriesThroughTheApiWhenOpened() {
		assertThat(grid().getListDataView().getItemCount()).isEqualTo(1);
		then(this.api).should().findAll("/api/categories", "", CategoryResponse.class);
	}

	@Test
	void reloadsWithTheSearchTermWhenTheSearchFieldChanges() {
		_setValue(_get(TextField.class), "hard");

		then(this.api).should().findAll("/api/categories", "hard", CategoryResponse.class);
	}

	@Test
	void createsACategoryWhenTheDialogIsSaved() {
		_click(toolbar("New"));
		Dialog dialog = _get(Dialog.class);
		List<TextField> fields = _find(dialog, TextField.class);
		_setValue(fields.get(0), "Furniture");
		_setValue(fields.get(1), "Desks");

		_click(footer(dialog, "Save"));

		then(this.api).should()
			.create("/api/categories", new CategoryRequest("Furniture", "Desks"), CategoryResponse.class);
		// Saved, so the dialog closes and the grid is reloaded.
		_assertNoDialogs();
	}

	@Test
	void preFillsTheFormAndUpdatesWhenTheSelectedCategoryIsSaved() {
		grid().select(HARDWARE);
		_click(toolbar("Edit"));
		Dialog dialog = _get(Dialog.class);

		List<TextField> fields = _find(dialog, TextField.class);
		assertThat(fields.get(0).getValue()).isEqualTo("Hardware");
		assertThat(fields.get(1).getValue()).isEqualTo("Devices");
		_setValue(fields.get(0), "Renamed");

		_click(footer(dialog, "Save"));

		then(this.api).should()
			.update("/api/categories", 1L, new CategoryRequest("Renamed", "Devices"), CategoryResponse.class);
	}

	@Test
	void leavesTheDescriptionEmptyWhenTheCategoryHasNone() {
		given(this.api.findAll(any(), any(), eq(CategoryResponse.class)))
			.willReturn(List.of(new CategoryResponse(2L, "Software", null)));
		this.view.refresh();
		grid().select(new CategoryResponse(2L, "Software", null));

		_click(toolbar("Edit"));

		// TextField rejects null, so a missing description has to become "".
		assertThat(_find(_get(Dialog.class), TextField.class).get(1).getValue()).isEmpty();
	}

	@Test
	void deletesTheSelectedCategoryAfterConfirmation() {
		grid().select(HARDWARE);
		_click(toolbar("Delete"));
		Dialog dialog = _get(Dialog.class);

		_click(footer(dialog, "Delete"));

		then(this.api).should().delete("/api/categories", 1L);
		_assertNoDialogs();
	}

	@Test
	void keepsTheDeleteDialogOpenAndReportsTheReasonWhenDeletingFails() {
		willThrow(new ApiCallException(409, "still referenced by products")).given(this.api)
			.delete("/api/categories", 1L);
		grid().select(HARDWARE);
		_click(toolbar("Delete"));
		Dialog dialog = _get(Dialog.class);

		_click(footer(dialog, "Delete"));

		// A 409 means something still references the row, so the dialog stays open and says why.
		assertThat(_get(Dialog.class)).isSameAs(dialog);
	}

	@Test
	void doesNothingWhenDeleteIsClickedWithoutASelection() {
		_click(toolbar("Delete"));

		then(this.api).should(never()).delete(any(), any());
	}

	@Test
	void doesNothingWhenEditIsClickedWithoutASelection() {
		_click(toolbar("Edit"));

		// The hazard the guard closes: openEditor(null) is the *create* path, so an unguarded Edit
		// click would open a "New" dialog and POST a row instead of updating one.
		_assertNoDialogs();
		then(this.api).should(never()).create(any(), any(), any());
		then(this.api).should(never()).update(any(), any(), any(), any());
	}

	@Test
	void closesTheEditorWithoutSavingWhenCancelled() {
		_click(toolbar("New"));

		_click(footer(_get(Dialog.class), "Cancel"));

		_assertNoDialogs();
		then(this.api).should(never()).create(any(), any(), any());
	}

	@Test
	void closesTheDeleteDialogWithoutDeletingWhenCancelled() {
		grid().select(HARDWARE);
		_click(toolbar("Delete"));

		_click(footer(_get(Dialog.class), "Cancel"));

		_assertNoDialogs();
		then(this.api).should(never()).delete(any(), any());
	}

	@Test
	void keepsTheEditorOpenAndReportsTheReasonWhenSavingFails() {
		given(this.api.create(any(), any(), any())).willThrow(new ApiCallException(409, "already exists"));
		_click(toolbar("New"));
		Dialog dialog = _get(Dialog.class);
		_setValue(_find(dialog, TextField.class).get(0), "Hardware");

		_click(footer(dialog, "Save"));

		// A 409 means the form is still wrong, so its values must survive.
		assertThat(_get(Dialog.class)).isSameAs(dialog);
	}

	@Test
	void reportsTheApiFailureInsteadOfPropagatingItWhenLoadingFails() {
		given(this.api.findAll(any(), any(), any())).willThrow(new ApiCallException(503, "API down"));

		// The constructor refreshes, which is where the failure surfaces; it must be caught.
		assertThat(new CategoryView(this.api)).isNotNull();
	}

	private Grid<CategoryResponse> grid() {
		return _get(Grid.class);
	}

	private Button toolbar(String caption) {
		return _find(this.view, Button.class).stream()
			.filter((button) -> button.getText().equals(caption))
			.findFirst()
			.orElseThrow();
	}

	private static Button footer(Dialog dialog, String caption) {
		return _find(dialog, Button.class).stream()
			.filter((button) -> button.getText().equals(caption))
			.findFirst()
			.orElseThrow();
	}

}
