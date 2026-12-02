package cloudpage.controller;

import cloudpage.dto.FolderContentItemDto;
import cloudpage.dto.PageResponseDto;
import cloudpage.dto.SavedSearchRequest;
import cloudpage.dto.SmartFolderDto;
import cloudpage.service.SavedSearchService;
import cloudpage.service.UserService;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API for virtual smart folders backed by saved query definitions (no physical directories).
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/smart-folders")
public class SmartFolderController {

  private final SavedSearchService savedSearchService;
  private final UserService userService;

  @PostMapping
  public ResponseEntity<SmartFolderDto> createSmartFolder(@RequestBody SavedSearchRequest request)
      throws IOException {
    var user = userService.getCurrentUser();
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(savedSearchService.createSmartFolder(user, request));
  }

  @GetMapping
  public List<SmartFolderDto> listSmartFolders() {
    var user = userService.getCurrentUser();
    return savedSearchService.listSmartFolders(user.getId());
  }

  @GetMapping("/{id}")
  public SmartFolderDto getSmartFolder(@PathVariable String id) {
    var user = userService.getCurrentUser();
    return savedSearchService.getSmartFolder(user.getId(), id);
  }

  @PutMapping("/{id}")
  public SmartFolderDto updateSmartFolder(
      @PathVariable String id, @RequestBody SavedSearchRequest request) throws IOException {
    var user = userService.getCurrentUser();
    return savedSearchService.updateSmartFolder(user, id, request);
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> deleteSmartFolder(@PathVariable String id) {
    var user = userService.getCurrentUser();
    savedSearchService.deleteSmartFolder(user.getId(), id);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{id}/content")
  public PageResponseDto<FolderContentItemDto> getSmartFolderContent(
      @PathVariable String id,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "50") int size,
      @RequestParam(required = false) String sort,
      @RequestParam(defaultValue = "true") boolean includeDirectorySizes)
      throws IOException {
    var user = userService.getCurrentUser();
    return savedSearchService.getSmartFolderContent(
        user, id, page, size, sort, includeDirectorySizes);
  }
}
