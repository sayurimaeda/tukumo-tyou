package com.example.tukumo_tyou;

public enum ButtonStyle {
    OFUDA("お札"),
    HITODAMA("人魂"),
    STONE("石灯籠と墓");

    private final String label;

    ButtonStyle(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
