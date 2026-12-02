package cloudpage.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ResourceTagRequest {
  private String path;
  private List<String> tagIds;
  private List<String> tagNames;
}
