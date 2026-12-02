package cloudpage.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public class FolderContentItemDto {

  private String name;
  private String path;
  private boolean directory;
  private long size;
  private String mimeType;
  private long lastModifiedAt;
  private boolean conflict;
  private String originalPath;
  private boolean duplicate;
  private List<String> tags;

  public FolderContentItemDto(
      String name,
      String path,
      boolean directory,
      long size,
      String mimeType,
      long lastModifiedAt) {
    this(name, path, directory, size, mimeType, lastModifiedAt, false, null, false, List.of());
  }

  public FolderContentItemDto(
      String name,
      String path,
      boolean directory,
      long size,
      String mimeType,
      long lastModifiedAt,
      boolean conflict,
      String originalPath) {
    this(
        name,
        path,
        directory,
        size,
        mimeType,
        lastModifiedAt,
        conflict,
        originalPath,
        false,
        List.of());
  }

  public FolderContentItemDto(
      String name,
      String path,
      boolean directory,
      long size,
      String mimeType,
      long lastModifiedAt,
      boolean conflict,
      String originalPath,
      boolean duplicate) {
    this(
        name,
        path,
        directory,
        size,
        mimeType,
        lastModifiedAt,
        conflict,
        originalPath,
        duplicate,
        List.of());
  }
}
