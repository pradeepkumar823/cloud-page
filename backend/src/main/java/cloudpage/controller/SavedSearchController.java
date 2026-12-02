package cloudpage.controller;

import cloudpage.dto.SavedSearchDto;
import cloudpage.dto.SavedSearchRequest;
import cloudpage.dto.SearchResult;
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

/** REST API for creating, managing, and running user-defined saved searches. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/saved-searches")
public class SavedSearchController {

  private final SavedSearchService savedSearchService;
  private final UserService userService;

  @PostMapping
  public ResponseEntity<SavedSearchDto> createSavedSearch(
      @RequestBody SavedSearchRequest request) throws IOException {
    var user = userService.getCurrentUser();
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(savedSearchService.createSavedSearch(user, request));
  }

  @GetMapping
  public List<SavedSearchDto> listSavedSearches() {
    var user = userService.getCurrentUser();
    return savedSearchService.listSavedSearches(user.getId());
  }

  @GetMapping("/{id}")
  public SavedSearchDto getSavedSearch(@PathVariable String id) {
    var user = userService.getCurrentUser();
    return savedSearchService.getSavedSearch(user.getId(), id);
  }

  @PutMapping("/{id}")
  public SavedSearchDto updateSavedSearch(
      @PathVariable String id, @RequestBody SavedSearchRequest request) throws IOException {
    var user = userService.getCurrentUser();
    return savedSearchService.updateSavedSearch(user, id, request);
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> deleteSavedSearch(@PathVariable String id) {
    var user = userService.getCurrentUser();
    savedSearchService.deleteSavedSearch(user.getId(), id);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{id}/execute")
  public List<SearchResult> executeSavedSearch(
      @PathVariable String id,
      @RequestParam(defaultValue = "50") int maxResults,
      @RequestParam(defaultValue = "60") int minScore)
      throws IOException {
    var user = userService.getCurrentUser();
    return savedSearchService.executeSavedSearch(user, id, maxResults, minScore);
  }
}
