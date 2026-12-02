package be.lafargue.paperwork.core.detection;

/** A type found in a document's text, with how many of its keywords matched (analyse-fonctionnelle.md 5.3). */
public record TypeCandidate(String name, int matchCount) {}
