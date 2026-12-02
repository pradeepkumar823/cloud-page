package cloudpage.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * A user-defined named query definition. When {@link #smartFolder} is {@code true}, it also acts as
 * a virtual smart folder backed by live evaluation rather than a physical directory.
 */
@Entity
@Table(
    name = "saved_searches",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_saved_search_owner_normalized_name",
            columnNames = {"owner_id", "normalized_name"}),
    indexes = @Index(name = "idx_saved_search_owner", columnList = "owner_id"))
@Getter
@Setter
public class SavedSearch {

  @Id private String id;

  @Column(name = "owner_id", nullable = false)
  private String ownerId;

  @Column(name = "name", nullable = false, length = 128)
  private String name;

  @Column(name = "normalized_name", nullable = false, length = 128)
  private String normalizedName;

  @Column(name = "smart_folder", nullable = false)
  private boolean smartFolder;

  @Column(name = "folder_path", nullable = false, length = 4096)
  private String folderPath = "";

  @Column(name = "query_text", length = 256)
  private String query;

  @ElementCollection(fetch = FetchType.EAGER)
  @CollectionTable(
      name = "saved_search_tags",
      joinColumns = @JoinColumn(name = "saved_search_id"))
  @Column(name = "tag_name", nullable = false, length = 64)
  private List<String> tags = new ArrayList<>();

  @Enumerated(EnumType.STRING)
  @Column(name = "tag_match_mode", nullable = false)
  private TagMatchMode tagMatchMode = TagMatchMode.ALL;

  @Column(name = "item_type", length = 16)
  private String type;

  @Column(name = "mime_type", length = 128)
  private String mimeType;

  @Column(name = "min_size")
  private Long minSize;

  @Column(name = "max_size")
  private Long maxSize;

  @Column(name = "modified_within_days")
  private Integer modifiedWithinDays;

  @Column(name = "modified_after")
  private Long modifiedAfter;

  @Column(name = "modified_before")
  private Long modifiedBefore;

  @Column(name = "shared_only")
  private Boolean sharedOnly;

  @Column(name = "sort_by", length = 32)
  private String sortBy;

  @Column(name = "ascending", nullable = false)
  private boolean ascending;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
