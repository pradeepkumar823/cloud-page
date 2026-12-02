package cloudpage.dto;

import cloudpage.model.TagMatchMode;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SavedSearchRequest {
  private String name;
  private Boolean smartFolder;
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
  private Boolean ascending;
}
