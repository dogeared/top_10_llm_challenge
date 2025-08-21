package dev.dogeared.model;

public class Top10ItemDto {
    private String title;

    public Top10ItemDto() {}

    public Top10ItemDto(String title) {
        this.title = title;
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
        Top10ItemDto item = (Top10ItemDto) obj;
        return title.equals(item.title);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(title);
    }
}