package dev.harmonia.benchmarks.thim;

import java.util.List;

public record OrdersPage(String title, List<Order> orders) {
    public record Order(String number, String customer, String total, boolean delayed, String status) {
    }
}
