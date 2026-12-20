package io.github.khys.favnavi;

/** One registered destination, optionally in a user-named category. */
public final class FavPlace {
    public static final String UNCATEGORIZED = "未分類";

    public final String name;
    public final String address;
    public final String category;
    public final double lat;
    public final double lon;

    public FavPlace(String name, String address, String category,
                    double lat, double lon) {
        this.name = name == null ? "" : name.trim();
        this.address = address == null ? "" : address.trim();
        this.category = category == null ? "" : category.trim();
        this.lat = lat;
        this.lon = lon;
    }

    public FavPlace(String name, String address, double lat, double lon) {
        this(name, address, "", lat, lon);
    }

    /** Category as shown in lists; blank reads as 未分類. */
    public String displayCategory() {
        return category.isEmpty() ? UNCATEGORIZED : category;
    }

    public FavPlace withCategory(String newCategory) {
        return new FavPlace(name, address, newCategory, lat, lon);
    }
}
