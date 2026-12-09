package be.lafargue.paperwork.core.definitions;

/**
 * A kind of tag (person, home, vehicle...): its name becomes the template variable in a rule's
 * path or name (e.g. {@code {vehicule}}), its color highlights its tags in the preview, a later
 * tranche (analyse-fonctionnelle.md 3.2, 8).
 */
public record Category(String id, String name, String color, boolean active) {

  public Category {
    id = Require.nonBlank(id, "id");
    name = Require.nonBlank(name, "name");
    color = Require.nonBlank(color, "color");
  }
}
