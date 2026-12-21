package com.example.datatrust.lineage;

import java.util.List;

/** Logical inputs of the movie-dw contracts, independent of physical engine storage. */
public final class MovieTables {
    private MovieTables() {}

    public static List<String> inputs(String id) {
        return switch (id) {
            case "B01" -> List.of("entity");
            case "B02", "B03", "B04" -> List.of("product", "review");
            case "B05", "B11", "B14" -> List.of("entity", "entity_product", "review");
            case "B06", "B07", "B10" -> List.of("entity_person", "person");
            case "B09" -> List.of("entity_person", "person", "entity_genre");
            case "B08" -> List.of("entity_genre", "genre_dim");
            case "B12", "S03" -> List.of("entity", "entity_genre", "entity_product", "review");
            case "B13" -> List.of("product");
            case "S01" -> List.of("entity", "entity_genre", "genre_dim", "entity_person", "person",
                    "entity_product", "review");
            case "S02" -> List.of("entity_genre", "entity_person", "person", "entity_product", "review");
            default -> List.of();
        };
    }
}
