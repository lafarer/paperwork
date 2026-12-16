package be.lafargue.paperwork.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Port: usage statistics per definition id (architecture.md 5, 8) — the creation date of a type,
 * category, tag or rule, and the last-used date and use count recorded at each archival
 * (analyse-fonctionnelle.md 3.7, 6.2).
 */
public interface UsageStore {

  Optional<Usage> find(String definitionId);

  List<Usage> findAll();

  /** Records a definition's creation date the first time it is seen; does nothing if an entry already exists. */
  void recordCreation(String definitionId, Instant createdAt);

  /**
   * Bumps the use count and last-used date of every id, after a successful archival. An id with no
   * prior entry (a definition that predates usage tracking) starts from {@code usedAt} as its
   * creation date, the best guess available.
   */
  void recordUsage(Set<String> definitionIds, Instant usedAt);

  void delete(String definitionId);

  /** Clears the last-used date and use count of every listed id, keeping its creation date. Ids with no entry are left alone. */
  void reset(Set<String> definitionIds);

  /** Same, for every id currently tracked - the inbox's "reset everything" action. */
  void resetAll();
}
