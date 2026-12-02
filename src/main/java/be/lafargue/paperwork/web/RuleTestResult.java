package be.lafargue.paperwork.web;

/** Preview of a draft rule's "contient" condition, before it is saved (analyse-fonctionnelle.md 6.2). */
public record RuleTestResult(boolean matchesCurrentDocument, int otherMatchCount) {}
