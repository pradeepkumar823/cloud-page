package cloudpage.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Data 
@Getter 
@Setter 
@NoArgsConstructor 
@AllArgsConstructor 
@JsonInclude (JsonInclude.Include.NON_NULL)
public class BulkItemResultDto {

    private String path;
    private boolean success;
    private String error;

    public static BulkItemResultDto ok(String path){
        return new BulkItemResultDto(path,true,null);
        
    }
    public static BulkItemResultDto error(String path,String error){
        return new BulkItemResultDto(path,false,error);
    }
}
