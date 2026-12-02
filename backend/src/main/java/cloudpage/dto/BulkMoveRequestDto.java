package cloudpage.dto;

import java.util.List;
import com.fasterxml.jackson.annotation.JsonAlias;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter 
@Setter 
@NoArgsConstructor 
@AllArgsConstructor 
public class BulkMoveRequestDto {

    @JsonAlias({"sourcepath","source","paths"})
    private List<String >sourcePath;

    @JsonAlias({"destinationfolder","targetFolder"})
    private String destinationFolder;

    
}
