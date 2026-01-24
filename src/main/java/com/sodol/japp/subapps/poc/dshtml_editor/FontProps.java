package com.sodol.japp.subapps.poc.dshtml_editor;

/**
 * Font properties resolved from CSS.
 * Bold and italic come from {@code <b>}/{@code <i>} tags, not from FontProps.
 */
public class FontProps {
    public final String family;
    public final int size;

    public FontProps(String family, int size) {
        this.family = family;
        this.size = size;
    }

    @Override
    public String toString() {
        return family + " " + size + "px";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FontProps fontProps = (FontProps) o;
        return size == fontProps.size && family.equals(fontProps.family);
    }

    @Override
    public int hashCode() {
        return 31 * family.hashCode() + size;
    }
}
