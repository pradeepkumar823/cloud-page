package cloudpage.repository;

import cloudpage.model.SavedSearch;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SavedSearchRepository extends JpaRepository<SavedSearch, String> {

  List<SavedSearch> findByOwnerIdOrderByUpdatedAtDesc(String ownerId);

  List<SavedSearch> findByOwnerIdAndSmartFolderTrueOrderByNameAsc(String ownerId);

  Optional<SavedSearch> findByIdAndOwnerId(String id, String ownerId);

  Optional<SavedSearch> findByOwnerIdAndNormalizedName(String ownerId, String normalizedName);
}
