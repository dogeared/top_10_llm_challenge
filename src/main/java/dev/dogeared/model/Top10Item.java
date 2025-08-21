package dev.dogeared.model;

public class Top10Item {
    private String id;
    private String title;

    public Top10Item() {}

    public Top10Item(String id, String title) {
        this.id = id;
        this.title = title;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        Top10Item item = (Top10Item) obj;
        return id.equals(item.id) && title.equals(item.title);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(id, title);
    }
}