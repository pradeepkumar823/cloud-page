package cloudpage.repository;

import cloudpage.model.Tag;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TagRepository extends JpaRepository<Tag, String> {

  List<Tag> findByOwnerIdOrderByNameAsc(String ownerId);

  Optional<Tag> findByIdAndOwnerId(String id, String ownerId);

  Optional<Tag> findByOwnerIdAndNormalizedName(String ownerId, String normalizedName);

  List<Tag> findByOwnerIdAndIdIn(String ownerId, Collection<String> ids);

  List<Tag> findByOwnerIdAndNormalizedNameIn(String ownerId, Collection<String> normalizedNames);
}
