package be.lafargue.paperwork.storage;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port: one analysis per document, indexed by its fingerprint (architecture.md 5). */
public interface AnalysisStore {

  Optional<Analysis> find(String sha256);

  List<Analysis> findAll();

  void save(Analysis analysis);

  void delete(String sha256);

  default List<Analysis> findByStatus(Analysis.Status status) {
    return findAll().stream().filter(analysis -> analysis.status() == status).toList();
  }

  /** Removes every analysis whose fingerprint is no longer in the inbox (architecture.md 6.1). */
  default void retainOnly(Set<String> sha256sToKeep) {
    for (Analysis analysis : findAll()) {
      if (!sha256sToKeep.contains(analysis.sha256())) {
        delete(analysis.sha256());
      }
    }
  }
}
