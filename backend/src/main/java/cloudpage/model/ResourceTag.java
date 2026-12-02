package cloudpage.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** Associates a {@link Tag} with an owned file or folder using its root-relative path. */
@Entity
@Table(
    name = "resource_tags",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_resource_tag_owner_tag_path",
            columnNames = {"owner_id", "tag_id", "relative_path"}),
    indexes = {
      @Index(name = "idx_resource_tag_owner_path", columnList = "owner_id,relative_path"),
      @Index(name = "idx_resource_tag_owner_tag", columnList = "owner_id,tag_id")
    })
@Getter
@Setter
public class ResourceTag {

  @Id private String id;

  @Column(name = "owner_id", nullable = false)
  private String ownerId;

  @Column(name = "tag_id", nullable = false)
  private String tagId;

  @Column(name = "relative_path", nullable = false, length = 4096)
  private String relativePath;

  @Enumerated(EnumType.STRING)
  @Column(name = "resource_type", nullable = false)
  private SharedResourceType resourceType;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;
}
