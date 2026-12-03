package com.example.datamodel.order;

/**
 * Lifecycle of an order. Stored as a string so the values stay readable in the database and in
 * logs, and so adding a state cannot silently renumber the existing rows.
 *
 * <p>{@code SHIPPED} and {@code CANCELLED} are terminal: the goods have left, or the stock has
 * already been given back.
 */
public enum OrderStatus {

	PENDING, PAID, SHIPPED, CANCELLED

}
