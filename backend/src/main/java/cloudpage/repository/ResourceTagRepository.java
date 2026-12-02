package cloudpage.repository;

import cloudpage.model.ResourceTag;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ResourceTagRepository extends JpaRepository<ResourceTag, String> {

  List<ResourceTag> findByOwnerId(String ownerId);

  List<ResourceTag> findByOwnerIdAndRelativePath(String ownerId, String relativePath);

  List<ResourceTag> findByOwnerIdAndRelativePathIn(String ownerId, Collection<String> relativePaths);

  List<ResourceTag> findByOwnerIdAndTagId(String ownerId, String tagId);

  List<ResourceTag> findByOwnerIdAndTagIdIn(String ownerId, Collection<String> tagIds);

  Optional<ResourceTag> findByOwnerIdAndTagIdAndRelativePath(
      String ownerId, String tagId, String relativePath);

  void deleteByOwnerIdAndTagId(String ownerId, String tagId);

  void deleteByOwnerIdAndRelativePath(String ownerId, String relativePath);

  void deleteByOwnerIdAndTagIdAndRelativePath(String ownerId, String tagId, String relativePath);
}
