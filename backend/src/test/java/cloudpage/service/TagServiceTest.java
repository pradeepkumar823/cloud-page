package cloudpage.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.*;

import cloudpage.dto.CreateTagRequest;
import cloudpage.dto.ResourceTagRequest;
import cloudpage.dto.ResourceTagsResponseDto;
import cloudpage.dto.TagDto;
import cloudpage.dto.UpdateTagRequest;
import cloudpage.exceptions.InvalidPathException;
import cloudpage.exceptions.ResourceAlreadyExistsException;
import cloudpage.exceptions.ResourceNotFoundException;
import cloudpage.model.ResourceTag;
import cloudpage.model.SavedSearch;
import cloudpage.model.SharedResourceType;
import cloudpage.model.Tag;
import cloudpage.model.TagMatchMode;
import cloudpage.model.User;
import cloudpage.repository.ResourceTagRepository;
import cloudpage.repository.SavedSearchRepository;
import cloudpage.repository.TagRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TagServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Mock private TagRepository tagRepository;
  @Mock private ResourceTagRepository resourceTagRepository;
  @Mock private SavedSearchRepository savedSearchRepository;

  @TempDir Path tempDir;

  private TagService tagService;
  private User owner;

  @BeforeEach
  void setUp() {
    tagService =
        new TagService(
            tagRepository,
            resourceTagRepository,
            savedSearchRepository,
            Clock.fixed(NOW, ZoneOffset.UTC));
    owner = new User();
    owner.setId("user-1");
    owner.setUsername("alice");
    owner.setRootFolderPath(tempDir.toString());
  }

  @Test
  void createTag_stripsHashAndPersistsNormalizedName() {
    when(tagRepository.findByOwnerIdAndNormalizedName("user-1", "university"))
        .thenReturn(Optional.empty());
    when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));

    TagDto created = tagService.createTag("user-1", new CreateTagRequest("#University", "#2563eb"));

    assertNotNull(created.getId());
    assertEquals("University", created.getName());
    assertEquals("#2563eb", created.getColor());
    assertEquals(0L, created.getResourceCount());
    assertEquals(NOW, created.getCreatedAt());
  }

  @Test
  void createTag_duplicateCaseInsensitive_throws409Conflict() {
    Tag existing = tag("t1", "user-1", "University");
    when(tagRepository.findByOwnerIdAndNormalizedName("user-1", "university"))
        .thenReturn(Optional.of(existing));

    assertThrows(
        ResourceAlreadyExistsException.class,
        () -> tagService.createTag("user-1", new CreateTagRequest("university", null)));
  }

  @Test
  void renameTag_updatesTagAndSynchronizesSavedSearches() {
    Tag existing = tag("t1", "user-1", "university");
    SavedSearch search = new SavedSearch();
    search.setId("ss-1");
    search.setOwnerId("user-1");
    search.setTags(new ArrayList<>(List.of("university", "security")));

    when(tagRepository.findByIdAndOwnerId("t1", "user-1")).thenReturn(Optional.of(existing));
    when(tagRepository.findByOwnerIdAndNormalizedName("user-1", "academic"))
        .thenReturn(Optional.empty());
    when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));
    when(savedSearchRepository.findByOwnerIdOrderByUpdatedAtDesc("user-1"))
        .thenReturn(List.of(search));
    when(resourceTagRepository.findByOwnerIdAndTagId("user-1", "t1")).thenReturn(List.of());

    TagDto updated = tagService.renameOrUpdateTag("user-1", "t1", new UpdateTagRequest("Academic", null));

    assertEquals("Academic", updated.getName());
    assertEquals(List.of("Academic", "security"), search.getTags());
    verify(savedSearchRepository).saveAll(List.of(search));
  }

  @Test
  void renameOrDeleteTag_otherUsersTag_throwsResourceNotFound() {
    when(tagRepository.findByIdAndOwnerId("t-other", "user-1")).thenReturn(Optional.empty());

    assertThrows(
        ResourceNotFoundException.class,
        () ->
            tagService.renameOrUpdateTag(
                "user-1", "t-other", new UpdateTagRequest("hijacked", null)));
    assertThrows(
        ResourceNotFoundException.class, () -> tagService.deleteTag("user-1", "t-other"));
  }

  @Test
  void deleteTag_removesResourceAssociationsAndTag() {
    Tag existing = tag("t1", "user-1", "important");
    when(tagRepository.findByIdAndOwnerId("t1", "user-1")).thenReturn(Optional.of(existing));

    tagService.deleteTag("user-1", "t1");

    verify(resourceTagRepository).deleteByOwnerIdAndTagId("user-1", "t1");
    verify(tagRepository).delete(existing);
  }

  @Test
  void assignTags_fileAndFolder_storesRelativePathsWithoutExposingAbsoluteServerPath()
      throws Exception {
    Path docsDir = Files.createDirectory(tempDir.resolve("docs"));
    Files.writeString(docsDir.resolve("thesis.pdf"), "pdf-content");

    Tag uni = tag("t1", "user-1", "university");
    when(tagRepository.findByIdAndOwnerId("t1", "user-1")).thenReturn(Optional.of(uni));
    when(tagRepository.findByOwnerIdAndNormalizedName("user-1", "security"))
        .thenReturn(Optional.empty());
    when(tagRepository.save(any(Tag.class))).thenAnswer(inv -> inv.getArgument(0));
    when(resourceTagRepository.findByOwnerIdAndRelativePath("user-1", "docs/thesis.pdf"))
        .thenReturn(List.of())
        .thenReturn(List.of(link("l1", "user-1", "t1", "docs/thesis.pdf", SharedResourceType.FILE)));
    when(tagRepository.findByOwnerIdAndIdIn(eq("user-1"), any())).thenReturn(List.of(uni));

    ResourceTagsResponseDto response =
        tagService.assignTags(
            owner, new ResourceTagRequest("docs/thesis.pdf", List.of("t1"), List.of("security")));

    assertEquals("docs/thesis.pdf", response.getPath());
    assertFalse(response.getPath().contains(tempDir.toString()));
    assertEquals(SharedResourceType.FILE, response.getResourceType());
    verify(resourceTagRepository).saveAll(anyIterable());
  }

  @Test
  void assignTags_pathTraversalTrashAbsoluteOrRoot_rejected() throws Exception {
    Files.createDirectory(tempDir.resolve(".trash"));
    Files.writeString(tempDir.resolve(".trash/secret.txt"), "x");

    assertThrows(
        InvalidPathException.class,
        () ->
            tagService.assignTags(
                owner, new ResourceTagRequest("../outside.txt", null, List.of("bad"))));
    assertThrows(
        InvalidPathException.class,
        () ->
            tagService.assignTags(
                owner, new ResourceTagRequest(".trash/secret.txt", null, List.of("bad"))));
    assertThrows(
        InvalidPathException.class,
        () ->
            tagService.assignTags(
                owner,
                new ResourceTagRequest(
                    tempDir.resolve("file.txt").toAbsolutePath().toString(),
                    null,
                    List.of("bad"))));
    assertThrows(
        InvalidPathException.class,
        () -> tagService.assignTags(owner, new ResourceTagRequest(".", null, List.of("bad"))));
  }

  @Test
  void assignTags_otherUsersTagId_throwsResourceNotFound() throws Exception {
    Files.writeString(tempDir.resolve("notes.txt"), "hello");
    when(tagRepository.findByIdAndOwnerId("foreign-tag", "user-1")).thenReturn(Optional.empty());

    assertThrows(
        ResourceNotFoundException.class,
        () ->
            tagService.assignTags(
                owner, new ResourceTagRequest("notes.txt", List.of("foreign-tag"), null)));
  }

  @Test
  void matchesTags_supportsAllAndAnyModesCaseInsensitively() {
    List<String> actual = List.of("University", "Security");
    assertTrue(TagService.matchesTags(actual, List.of("#university", "security"), TagMatchMode.ALL));
    assertFalse(
        TagService.matchesTags(actual, List.of("university", "important"), TagMatchMode.ALL));
    assertTrue(
        TagService.matchesTags(actual, List.of("university", "important"), TagMatchMode.ANY));
  }

  @Test
  void relocatePathTags_movesDirectoryAndNestedChildren() {
    ResourceTag dirLink = link("l1", "user-1", "t1", "docs", SharedResourceType.FOLDER);
    ResourceTag childLink = link("l2", "user-1", "t2", "docs/thesis.pdf", SharedResourceType.FILE);
    ResourceTag siblingLink =
        link("l3", "user-1", "t1", "docs-extra/other.txt", SharedResourceType.FILE);

    when(resourceTagRepository.findByOwnerId("user-1"))
        .thenReturn(List.of(dirLink, childLink, siblingLink));

    tagService.relocatePathTags("user-1", "docs", "archive/docs", true);

    assertEquals("archive/docs", dirLink.getRelativePath());
    assertEquals("archive/docs/thesis.pdf", childLink.getRelativePath());
    assertEquals("docs-extra/other.txt", siblingLink.getRelativePath());
    verify(resourceTagRepository).saveAll(List.of(dirLink, childLink));
  }

  private static Tag tag(String id, String ownerId, String name) {
    Tag t = new Tag();
    t.setId(id);
    t.setOwnerId(ownerId);
    t.setName(name);
    t.setNormalizedName(name.toLowerCase());
    t.setCreatedAt(NOW);
    t.setUpdatedAt(NOW);
    return t;
  }

  private static ResourceTag link(
      String id, String ownerId, String tagId, String path, SharedResourceType type) {
    ResourceTag rt = new ResourceTag();
    rt.setId(id);
    rt.setOwnerId(ownerId);
    rt.setTagId(tagId);
    rt.setRelativePath(path);
    rt.setResourceType(type);
    rt.setCreatedAt(NOW);
    return rt;
  }
}
