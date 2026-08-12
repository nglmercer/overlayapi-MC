package dev.streamoverlay.alert;

/** The element kinds an alert may contain. Anything else is rejected during validation. */
public enum ElementType {
    IMAGE,
    VIDEO,
    AUDIO,
    SOLID;

    public static ElementType parse(String value) {
        if (value == null) {
            throw new IllegalArgumentException("element type is required");
        }
        for (ElementType type : values()) {
            if (type.name().equalsIgnoreCase(value.trim())) {
                return type;
            }
        }
        throw new IllegalArgumentException("unknown element type: " + value);
    }
}
