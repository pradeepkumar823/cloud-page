package cloudpage.dto;

import java.util.Collections;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Setter 
@Getter 
@NoArgsConstructor 
@AllArgsConstructor
public class BulkOperationResponseDto {
    private int total;
    private int successCount;
    private int failedCount;

    private List<BulkItemResultDto> results;

    public static BulkOperationResponseDto fromResults(List<BulkItemResultDto>results){
        if(results==null){
            return new BulkOperationResponseDto(0,0,0, Collections.emptyList());
        }
        int total=results.size();
        int successCount= (int)results.stream().filter(BulkItemResultDto::isSuccess).count();
        int failedCount=total-successCount;
        
        return new BulkOperationResponseDto(total,successCount,failedCount, results);
    }
    
}
