package com.nhom5.canteen.model;

import java.util.List;

// One order of the API. createdAt is ISO 8601 UTC; name and price come from the order line, not the menu.
public record Order(long id, String status, String createdAt, int total, List<Item> items) {
    public record Item(long dishId, String name, int price, int quantity, int subtotal) {}
}
