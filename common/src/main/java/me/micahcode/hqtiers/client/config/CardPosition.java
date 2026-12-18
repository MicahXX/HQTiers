package me.micahcode.hqtiers.client.config;

public enum CardPosition {
    TOP_LEFT("Top left"), TOP("Top center"), TOP_RIGHT("Top right"), LEFT("Left side");

    public final String label;

    CardPosition(String label) {
        this.label = label;
    }
}
