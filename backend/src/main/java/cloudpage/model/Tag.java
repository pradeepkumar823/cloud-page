package cloudpage.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

/** A user-defined metadata tag that can be attached to files and folders. */
@Entity
@Table(
    name = "tags",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_tag_owner_normalized_name",
            columnNames = {"owner_id", "normalized_name"}),
    indexes = @Index(name = "idx_tag_owner", columnList = "owner_id"))
@Getter
@Setter
public class Tag {

  @Id private String id;

  @Column(name = "owner_id", nullable = false)
  private String ownerId;

  @Column(name = "name", nullable = false, length = 64)
  private String name;

  @Column(name = "normalized_name", nullable = false, length = 64)
  private String normalizedName;

  @Column(name = "color", length = 32)
  private String color;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
