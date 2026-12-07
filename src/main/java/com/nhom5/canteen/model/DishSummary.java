package com.nhom5.canteen.model;

// One item of GET /api/dishes. available means stock > 0.
public record DishSummary(long id, String name, String category, int price, String imageUrl, boolean available) {}
