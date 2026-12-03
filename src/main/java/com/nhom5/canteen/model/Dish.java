package com.nhom5.canteen.model;

// GET /api/dishes/{id}: the list fields plus description.
public record Dish(long id, String name, String category, String description, int price, String imageUrl,
                   boolean available) {}
