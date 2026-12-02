package cloudpage.dto;

import cloudpage.model.SharedResourceType;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ResourceTagsResponseDto {
  private String path;
  private SharedResourceType resourceType;
  private List<TagDto> tags;
}
