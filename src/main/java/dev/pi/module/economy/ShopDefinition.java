package dev.pi.module.economy;

import java.util.Map;

public record ShopDefinition(String title, int size, Map<Integer, ShopItem> items) {
}