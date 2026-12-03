package com.example.datamodel.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.category.Category;
import com.example.datamodel.customer.Customer;
import com.example.datamodel.customer.CustomerRepository;
import com.example.datamodel.product.Product;
import com.example.datamodel.product.ProductRepository;

/**
 * Service-layer unit test for the order lifecycle: no Spring context, all three collaborators are
 * mocks. The stock arithmetic is asserted on the Product instances themselves, which is what the
 * real transaction would flush.
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	private static final OrderRequest ONE_KEYBOARD = new OrderRequest(1L,
			List.of(new OrderRequest.OrderItemRequest(10L, 2)));

	@Mock
	private OrderRepository orders;

	@Mock
	private CustomerRepository customers;

	@Mock
	private ProductRepository products;

	private OrderService service;

	@BeforeEach
	void createService() {
		this.service = new OrderService(this.orders, this.customers, this.products);
	}

	@Test
	void shouldReturnAllOrders_whenNoCustomerFilterIsGiven() {
		given(this.orders.findAll(PAGEABLE))
			.willReturn(new PageImpl<>(List.of(order(100L, OrderStatus.PENDING, keyboard(5), 2))));

		Page<OrderResponse> page = this.service.findAll(PAGEABLE, null);

		assertThat(page.getContent()).singleElement()
			.satisfies(response -> assertThat(response.customerName()).isEqualTo("Ada Lovelace"));
		then(this.orders).should(never()).findByCustomerId(anyLong(), any());
	}

	@Test
	void shouldReturnOnlyThatCustomersOrders_whenAFilterIsGiven() {
		given(this.orders.findByCustomerId(1L, PAGEABLE)).willReturn(new PageImpl<>(List.of()));

		assertThat(this.service.findAll(PAGEABLE, 1L).getContent()).isEmpty();
		then(this.orders).should(never()).findAll(any(Pageable.class));
	}

	@Test
	void shouldReturnOrderWithFlattenedLinesAndTotal_whenIdExists() {
		given(this.orders.findById(100L))
			.willReturn(Optional.of(order(100L, OrderStatus.PAID, keyboard(5), 2)));

		OrderResponse response = this.service.findById(100L);

		assertThat(response.id()).isEqualTo(100L);
		assertThat(response.customerId()).isEqualTo(1L);
		assertThat(response.customerName()).isEqualTo("Ada Lovelace");
		assertThat(response.status()).isEqualTo(OrderStatus.PAID);
		assertThat(response.items()).singleElement().satisfies(line -> {
			assertThat(line.productId()).isEqualTo(10L);
			assertThat(line.productName()).isEqualTo("Mechanical Keyboard");
			assertThat(line.quantity()).isEqualTo(2);
			assertThat(line.unitPrice()).isEqualByComparingTo("89.99");
			assertThat(line.lineTotal()).isEqualByComparingTo("179.98");
		});
		assertThat(response.total()).isEqualByComparingTo("179.98");
	}

	@Test
	void shouldThrowNotFound_whenOrderDoesNotExist() {
		given(this.orders.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Order 99 not found");
	}

	@Test
	void shouldPlaceOrderSnapshottingPriceAndDecrementingStock() {
		Product keyboard = keyboard(5);
		given(this.customers.findById(1L)).willReturn(Optional.of(customer()));
		given(this.products.findById(10L)).willReturn(Optional.of(keyboard));
		given(this.orders.save(any(Order.class))).willAnswer(invocation -> {
			Order saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 100L);
			return saved;
		});

		OrderResponse response = this.service.place(ONE_KEYBOARD);

		assertThat(response.id()).isEqualTo(100L);
		assertThat(response.status()).isEqualTo(OrderStatus.PENDING);
		assertThat(response.total()).isEqualByComparingTo("179.98");
		// The stock moved, and the line kept the price as it was at placement.
		assertThat(keyboard.getQuantityInStock()).isEqualTo(3);
		assertThat(response.items().get(0).unitPrice()).isEqualByComparingTo("89.99");
	}

	@Test
	void shouldThrowNotFound_whenTheCustomerDoesNotExist() {
		given(this.customers.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.place(new OrderRequest(99L,
				List.of(new OrderRequest.OrderItemRequest(10L, 1))))).isInstanceOf(NotFoundException.class)
			.hasMessage("Customer 99 not found");

		then(this.orders).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenAnOrderedProductDoesNotExist() {
		given(this.customers.findById(1L)).willReturn(Optional.of(customer()));
		given(this.products.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.place(new OrderRequest(1L,
				List.of(new OrderRequest.OrderItemRequest(99L, 1))))).isInstanceOf(NotFoundException.class)
			.hasMessage("Product 99 not found");

		then(this.orders).should(never()).save(any());
	}

	@Test
	void shouldThrowConflict_whenThereIsNotEnoughStock() {
		given(this.customers.findById(1L)).willReturn(Optional.of(customer()));
		given(this.products.findById(10L)).willReturn(Optional.of(keyboard(1)));

		assertThatThrownBy(() -> this.service.place(ONE_KEYBOARD)).isInstanceOf(ConflictException.class)
			.hasMessage("Insufficient stock for product 'Mechanical Keyboard': requested 2, available 1");

		then(this.orders).should(never()).save(any());
	}

	@Test
	void shouldNotOversell_whenTwoLinesAskForTheSameProduct() {
		// Five in stock, two lines of three: the first takes it to two, so the second must fail
		// rather than the pair together selling six.
		Product keyboard = keyboard(5);
		given(this.customers.findById(1L)).willReturn(Optional.of(customer()));
		given(this.products.findById(10L)).willReturn(Optional.of(keyboard));

		OrderRequest twoLines = new OrderRequest(1L, List.of(new OrderRequest.OrderItemRequest(10L, 3),
				new OrderRequest.OrderItemRequest(10L, 3)));

		assertThatThrownBy(() -> this.service.place(twoLines)).isInstanceOf(ConflictException.class)
			.hasMessage("Insufficient stock for product 'Mechanical Keyboard': requested 3, available 2");

		then(this.orders).should(never()).save(any());
	}

	@Test
	void shouldMovePendingToPaid_withoutTouchingStock() {
		Product keyboard = keyboard(5);
		given(this.orders.findById(100L))
			.willReturn(Optional.of(order(100L, OrderStatus.PENDING, keyboard, 2)));

		OrderResponse response = this.service.changeStatus(100L, new OrderStatusRequest(OrderStatus.PAID));

		assertThat(response.status()).isEqualTo(OrderStatus.PAID);
		assertThat(keyboard.getQuantityInStock()).isEqualTo(5);
	}

	@Test
	void shouldRestoreStock_whenAnOrderIsCancelled() {
		// The order took 2 of the 5, so the product is left holding 3 until it is given back.
		Product keyboard = keyboard(3);
		given(this.orders.findById(100L))
			.willReturn(Optional.of(order(100L, OrderStatus.PENDING, keyboard, 2)));

		OrderResponse response = this.service.changeStatus(100L, new OrderStatusRequest(OrderStatus.CANCELLED));

		assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
		assertThat(keyboard.getQuantityInStock()).isEqualTo(5);
	}

	@Test
	void shouldRefuseToShipAnOrderThatIsStillPending() {
		given(this.orders.findById(100L))
			.willReturn(Optional.of(order(100L, OrderStatus.PENDING, keyboard(5), 2)));

		assertThatThrownBy(() -> this.service.changeStatus(100L, new OrderStatusRequest(OrderStatus.SHIPPED)))
			.isInstanceOf(ConflictException.class)
			.hasMessage("An order cannot move from PENDING to SHIPPED");
	}

	@Test
	void shouldRefuseToMoveOutOfATerminalState() {
		Product keyboard = keyboard(5);
		given(this.orders.findById(100L))
			.willReturn(Optional.of(order(100L, OrderStatus.CANCELLED, keyboard, 2)));

		assertThatThrownBy(() -> this.service.changeStatus(100L, new OrderStatusRequest(OrderStatus.PAID)))
			.isInstanceOf(ConflictException.class)
			.hasMessage("An order cannot move from CANCELLED to PAID");

		// A second cancellation must not hand the stock back twice.
		assertThat(keyboard.getQuantityInStock()).isEqualTo(5);
	}

	@Test
	void shouldThrowNotFound_whenChangingTheStatusOfAnUnknownOrder() {
		given(this.orders.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.changeStatus(99L, new OrderStatusRequest(OrderStatus.PAID)))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Order 99 not found");
	}

	@Test
	void shouldDeleteACancelledOrder() {
		Order cancelled = order(100L, OrderStatus.CANCELLED, keyboard(5), 2);
		given(this.orders.findById(100L)).willReturn(Optional.of(cancelled));

		this.service.delete(100L);

		then(this.orders).should().delete(cancelled);
	}

	@Test
	void shouldRefuseToDeleteAnOrderThatIsNotCancelled() {
		given(this.orders.findById(100L))
			.willReturn(Optional.of(order(100L, OrderStatus.PAID, keyboard(5), 2)));

		assertThatThrownBy(() -> this.service.delete(100L)).isInstanceOf(ConflictException.class)
			.hasMessage("Only a cancelled order can be deleted; order 100 is PAID");

		then(this.orders).should(never()).delete(any());
	}

	@Test
	void shouldThrowNotFound_whenDeletingAnUnknownOrder() {
		given(this.orders.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Order 99 not found");
	}

	private static Customer customer() {
		Customer customer = new Customer("Ada Lovelace", "ada@example.com", null);
		ReflectionTestUtils.setField(customer, "id", 1L);
		return customer;
	}

	private static Product keyboard(int quantityInStock) {
		Category hardware = new Category("Hardware", null);
		ReflectionTestUtils.setField(hardware, "id", 1L);
		Product product = new Product("Mechanical Keyboard", null, new BigDecimal("89.99"), quantityInStock,
				hardware);
		ReflectionTestUtils.setField(product, "id", 10L);
		return product;
	}

	private static Order order(long id, OrderStatus status, Product product, int quantity) {
		Order order = new Order(customer());
		order.addItem(product, quantity, product.getPrice());
		order.setStatus(status);
		ReflectionTestUtils.setField(order, "id", id);
		return order;
	}

}
