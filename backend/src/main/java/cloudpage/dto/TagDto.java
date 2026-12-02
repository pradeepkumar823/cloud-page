package cloudpage.dto;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TagDto {
  private String id;
  private String name;
  private String color;
  private long resourceCount;
  private Instant createdAt;
  private Instant updatedAt;
}
