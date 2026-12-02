package cloudpage.dto;

import cloudpage.model.TagMatchMode;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Virtual folder view backed by a saved query definition rather than a physical directory. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SmartFolderDto {
  private String id;
  private String name;
  private String folderPath;
  private String query;
  private List<String> tags;
  private TagMatchMode tagMatchMode;
  private String type;
  private String mimeType;
  private Long minSize;
  private Long maxSize;
  private Integer modifiedWithinDays;
  private Long modifiedAfter;
  private Long modifiedBefore;
  private Boolean sharedOnly;
  private String sortBy;
  private boolean ascending;
  private Instant createdAt;
  private Instant updatedAt;
}
