package cloudpage.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import cloudpage.dto.BulkDeleteRequestDto;
import cloudpage.dto.BulkMoveRequestDto;
import cloudpage.dto.BulkOperationResponseDto;
import cloudpage.service.BulkService;
import cloudpage.service.UserService;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/bulk")
public class BulkController {

    private final BulkService bulkService;
    private final UserService userService;



    @RequestMapping(
        value="/delete",
        method = {RequestMethod.POST,RequestMethod.DELETE}
    )
    public ResponseEntity<BulkOperationResponseDto>bulkDelete(@RequestBody BulkDeleteRequestDto request){
            var user =userService.getCurrentUser();
            BulkOperationResponseDto respose= bulkService.bulkDelete(user.getRootFolderPath(),user.getId(), request);
            return ResponseEntity.ok(respose);
        }

    @PostMapping("/move")
    public ResponseEntity<BulkOperationResponseDto>bulkMove(@RequestBody BulkMoveRequestDto request){
    var user =userService.getCurrentUser();
    BulkOperationResponseDto respose= bulkService.bulkMove(user.getRootFolderPath(), request);
    return ResponseEntity.ok(respose);
    }
}
