package dev.harmonia.samples.components;

public record Product(
        String sku,
        String name,
        String description,
        String price,
        int inventory,
        String tone,
        String status,
        String url) {
}
