package cloudpage.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import cloudpage.dto.FolderContentItemDto;
import cloudpage.dto.PageResponseDto;
import cloudpage.dto.SearchFilter;
import cloudpage.dto.SearchResult;
import cloudpage.model.ResourceTag;
import cloudpage.model.SharedResourceType;
import cloudpage.model.Tag;
import cloudpage.model.TagMatchMode;
import cloudpage.repository.ResourceShareRepository;
import cloudpage.repository.ResourceTagRepository;
import cloudpage.repository.SavedSearchRepository;
import cloudpage.repository.TagRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FolderTagFilteringTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Mock private TagRepository tagRepository;
  @Mock private ResourceTagRepository resourceTagRepository;
  @Mock private SavedSearchRepository savedSearchRepository;
  @Mock private ResourceShareRepository resourceShareRepository;

  @TempDir Path tempDir;

  private FolderService folderService;

  @BeforeEach
  void setUp() {
    Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
    TagService tagService =
        new TagService(
            tagRepository, resourceTagRepository, savedSearchRepository, fixedClock);
    folderService =
        new FolderService(
            new DuplicateDetector(), tagService, resourceShareRepository, fixedClock);
  }

  @Test
  void getFolderContentPage_filtersByTagsAndSupportsAllAndAnyModes() throws Exception {
    Files.createDirectory(tempDir.resolve("uni-folder"));
    Files.writeString(tempDir.resolve("thesis.pdf"), "pdf");
    Files.writeString(tempDir.resolve("notes.txt"), "txt");

    Tag uni = tag("t1", "university");
    Tag sec = tag("t2", "security");

    when(resourceTagRepository.findByOwnerIdAndRelativePathIn(eq("user-1"), any()))
        .thenReturn(
            List.of(
                link("1", "t1", "uni-folder", SharedResourceType.FOLDER),
                link("2", "t1", "thesis.pdf", SharedResourceType.FILE),
                link("3", "t2", "thesis.pdf", SharedResourceType.FILE)));
    when(tagRepository.findByOwnerIdAndIdIn(eq("user-1"), any())).thenReturn(List.of(uni, sec));

    PageResponseDto<FolderContentItemDto> allMatch =
        folderService.getFolderContentPage(
            "user-1",
            tempDir.toString(),
            "",
            0,
            10,
            "name,asc",
            true,
            false,
            List.of("university", "security"),
            TagMatchMode.ALL);

    assertEquals(1L, allMatch.getTotalElements());
    assertEquals("thesis.pdf", allMatch.getContent().get(0).getName());
    assertEquals(List.of("security", "university"), allMatch.getContent().get(0).getTags());

    PageResponseDto<FolderContentItemDto> anyMatch =
        folderService.getFolderContentPage(
            "user-1",
            tempDir.toString(),
            "",
            0,
            10,
            "name,asc",
            true,
            false,
            List.of("university", "security"),
            TagMatchMode.ANY);

    assertEquals(2L, anyMatch.getTotalElements());
  }

  @Test
  void searchInFolder_filtersByTagsWithoutRequiringTextQuery() throws Exception {
    Files.writeString(tempDir.resolve("thesis.pdf"), "pdf");
    Files.writeString(tempDir.resolve("other.pdf"), "pdf");

    Tag uni = tag("t1", "university");
    when(resourceTagRepository.findByOwnerId("user-1"))
        .thenReturn(List.of(link("1", "t1", "thesis.pdf", SharedResourceType.FILE)));
    when(tagRepository.findByOwnerIdAndIdIn(eq("user-1"), any())).thenReturn(List.of(uni));

    SearchFilter filter = new SearchFilter();
    filter.setTags(List.of("university"));
    filter.setTagMatchMode(TagMatchMode.ALL);

    List<SearchResult> results =
        folderService.searchInFolder("user-1", tempDir.toString(), "", "", 20, 60, filter);

    assertEquals(1, results.size());
    assertEquals("thesis.pdf", results.get(0).getPath());
    assertEquals(List.of("university"), results.get(0).getTags());
  }

  private static Tag tag(String id, String name) {
    Tag t = new Tag();
    t.setId(id);
    t.setOwnerId("user-1");
    t.setName(name);
    t.setNormalizedName(name);
    t.setCreatedAt(NOW);
    t.setUpdatedAt(NOW);
    return t;
  }

  private static ResourceTag link(
      String id, String tagId, String path, SharedResourceType type) {
    ResourceTag rt = new ResourceTag();
    rt.setId(id);
    rt.setOwnerId("user-1");
    rt.setTagId(tagId);
    rt.setRelativePath(path);
    rt.setResourceType(type);
    rt.setCreatedAt(NOW);
    return rt;
  }
}
