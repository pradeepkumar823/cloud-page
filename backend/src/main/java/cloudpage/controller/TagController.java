package cloudpage.controller;

import cloudpage.dto.CreateTagRequest;
import cloudpage.dto.ResourceTagRequest;
import cloudpage.dto.ResourceTagsResponseDto;
import cloudpage.dto.TagDto;
import cloudpage.dto.UpdateTagRequest;
import cloudpage.service.TagService;
import cloudpage.service.UserService;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST API for creating, managing, and assigning user-defined tags on Cloud files and folders. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/tags")
public class TagController {

  private final TagService tagService;
  private final UserService userService;

  @PostMapping
  public ResponseEntity<TagDto> createTag(@RequestBody CreateTagRequest request) {
    var user = userService.getCurrentUser();
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(tagService.createTag(user.getId(), request));
  }

  @GetMapping
  public List<TagDto> listTags() {
    var user = userService.getCurrentUser();
    return tagService.listTags(user.getId());
  }

  @PatchMapping("/{tagId}")
  public TagDto renameOrUpdateTag(
      @PathVariable String tagId, @RequestBody UpdateTagRequest request) {
    var user = userService.getCurrentUser();
    return tagService.renameOrUpdateTag(user.getId(), tagId, request);
  }

  @DeleteMapping("/{tagId}")
  public ResponseEntity<Void> deleteTag(@PathVariable String tagId) {
    var user = userService.getCurrentUser();
    tagService.deleteTag(user.getId(), tagId);
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/assign")
  public ResourceTagsResponseDto assignTags(@RequestBody ResourceTagRequest request)
      throws IOException {
    var user = userService.getCurrentUser();
    return tagService.assignTags(user, request);
  }

  @PostMapping("/remove")
  public ResourceTagsResponseDto removeTags(@RequestBody ResourceTagRequest request)
      throws IOException {
    var user = userService.getCurrentUser();
    return tagService.removeTags(user, request);
  }

  @GetMapping("/resource")
  public ResourceTagsResponseDto getResourceTags(@RequestParam String path) throws IOException {
    var user = userService.getCurrentUser();
    return tagService.getTagsForResource(user, path);
  }
}
