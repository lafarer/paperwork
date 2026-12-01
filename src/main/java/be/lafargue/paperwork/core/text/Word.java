package be.lafargue.paperwork.core.text;

/** A word as found in the original document, with its position. */
public record Word(String text, Rectangle rectangle) {}
