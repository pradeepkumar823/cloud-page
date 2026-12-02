package cloudpage.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public class SearchResult {
  private String name;
  private String path;
  private String type;
  private Long size;
  private String mimeType;
  private Long lastModifiedAt;
  private int score;
  private List<String> tags;

  public SearchResult(
      String name,
      String path,
      String type,
      Long size,
      String mimeType,
      Long lastModifiedAt,
      int score) {
    this(name, path, type, size, mimeType, lastModifiedAt, score, List.of());
  }
}
