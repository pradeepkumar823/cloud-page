package cloudpage.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import cloudpage.dto.FolderContentItemDto;
import cloudpage.dto.PageResponseDto;
import cloudpage.dto.SavedSearchDto;
import cloudpage.dto.SavedSearchRequest;
import cloudpage.dto.SearchResult;
import cloudpage.dto.SmartFolderDto;
import cloudpage.exceptions.InvalidPathException;
import cloudpage.exceptions.ResourceAlreadyExistsException;
import cloudpage.exceptions.ResourceNotFoundException;
import cloudpage.model.ResourceShare;
import cloudpage.model.ResourceTag;
import cloudpage.model.SavedSearch;
import cloudpage.model.SharedResourceType;
import cloudpage.model.Tag;
import cloudpage.model.TagMatchMode;
import cloudpage.model.User;
import cloudpage.repository.ResourceShareRepository;
import cloudpage.repository.ResourceTagRepository;
import cloudpage.repository.SavedSearchRepository;
import cloudpage.repository.TagRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SavedSearchServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Mock private SavedSearchRepository savedSearchRepository;
  @Mock private TagRepository tagRepository;
  @Mock private ResourceTagRepository resourceTagRepository;
  @Mock private ResourceShareRepository resourceShareRepository;

  @TempDir Path tempDir;

  private SavedSearchService savedSearchService;
  private User owner;
  private final Map<String, SavedSearch> store = new HashMap<>();

  @BeforeEach
  void setUp() {
    Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
    TagService tagService =
        new TagService(
            tagRepository, resourceTagRepository, savedSearchRepository, fixedClock);
    FolderService folderService =
        new FolderService(
            new DuplicateDetector(), tagService, resourceShareRepository, fixedClock);
    savedSearchService = new SavedSearchService(savedSearchRepository, folderService, fixedClock);

    owner = new User();
    owner.setId("user-1");
    owner.setUsername("alice");
    owner.setRootFolderPath(tempDir.toString());

    lenient()
        .when(savedSearchRepository.save(any(SavedSearch.class)))
        .thenAnswer(
            inv -> {
              SavedSearch entity = inv.getArgument(0);
              store.put(entity.getId(), entity);
              return entity;
            });
    lenient()
        .when(savedSearchRepository.findByIdAndOwnerId(any(), any()))
        .thenAnswer(
            inv -> {
              String id = inv.getArgument(0);
              String userId = inv.getArgument(1);
              SavedSearch entity = store.get(id);
              if (entity != null && entity.getOwnerId().equals(userId)) {
                return Optional.of(entity);
              }
              return Optional.empty();
            });
  }

  @Test
  void createSavedSearch_persistsAndExecutesTagPlusDateAndMimeFilters() throws Exception {
    Path uniDir = Files.createDirectory(tempDir.resolve("uni"));
    Path recentPdf = Files.writeString(uniDir.resolve("thesis.pdf"), "pdf-bytes");
    Path oldPdf = Files.writeString(uniDir.resolve("old-thesis.pdf"), "old-pdf");
    Path recentTxt = Files.writeString(uniDir.resolve("notes.txt"), "notes");

    Files.setLastModifiedTime(recentPdf, FileTime.from(NOW.minus(5, ChronoUnit.DAYS)));
    Files.setLastModifiedTime(oldPdf, FileTime.from(NOW.minus(45, ChronoUnit.DAYS)));
    Files.setLastModifiedTime(recentTxt, FileTime.from(NOW.minus(2, ChronoUnit.DAYS)));

    Tag tUni = tag("t1", "university");
    Tag tSec = tag("t2", "security");
    when(resourceTagRepository.findByOwnerId("user-1"))
        .thenReturn(
            List.of(
                link("1", "t1", "uni/thesis.pdf"),
                link("2", "t2", "uni/thesis.pdf"),
                link("3", "t1", "uni/old-thesis.pdf"),
                link("4", "t2", "uni/old-thesis.pdf"),
                link("5", "t1", "uni/notes.txt"),
                link("6", "t2", "uni/notes.txt")));
    when(tagRepository.findByOwnerIdAndIdIn(eq("user-1"), any()))
        .thenReturn(List.of(tUni, tSec));

    SavedSearchRequest req = new SavedSearchRequest();
    req.setName("University Security Recent PDFs");
    req.setTags(List.of("university", "security"));
    req.setTagMatchMode(TagMatchMode.ALL);
    req.setMimeType("application/pdf");
    req.setModifiedWithinDays(30);

    SavedSearchDto saved = savedSearchService.createSavedSearch(owner, req);
    List<SearchResult> results = savedSearchService.executeSavedSearch(owner, saved.getId(), 20, 0);

    assertEquals(1, results.size());
    assertEquals("uni/thesis.pdf", results.get(0).getPath());
    assertFalse(results.get(0).getPath().contains(tempDir.toString()));
    assertEquals(List.of("security", "university"), results.get(0).getTags());
  }

  @Test
  void smartFolder_isVirtualAndCreatesNoPhysicalDirectory() throws Exception {
    Files.writeString(tempDir.resolve("contract.pdf"), "data");
    Files.writeString(tempDir.resolve("draft.txt"), "data");

    Tag tImp = tag("t1", "important");
    when(resourceTagRepository.findByOwnerId("user-1"))
        .thenReturn(List.of(link("1", "t1", "contract.pdf")));
    when(tagRepository.findByOwnerIdAndIdIn(eq("user-1"), any())).thenReturn(List.of(tImp));

    SavedSearchRequest req = new SavedSearchRequest();
    req.setName("Important View");
    req.setTags(List.of("important"));

    SmartFolderDto smartFolder = savedSearchService.createSmartFolder(owner, req);

    assertFalse(Files.exists(tempDir.resolve("Important View")));

    PageResponseDto<FolderContentItemDto> page =
        savedSearchService.getSmartFolderContent(
            owner, smartFolder.getId(), 0, 10, "name,asc", true);

    assertEquals(1L, page.getTotalElements());
    assertEquals("contract.pdf", page.getContent().get(0).getPath());
    assertEquals(List.of("important"), page.getContent().get(0).getTags());
  }

  @Test
  void savedSearch_sharedOnlyFilter_matchesActiveSharesAndExcludesRevoked() throws Exception {
    Files.writeString(tempDir.resolve("shared.txt"), "s");
    Files.writeString(tempDir.resolve("revoked.txt"), "r");

    ResourceShare active = new ResourceShare();
    active.setOwnerId("user-1");
    active.setRelativePath("shared.txt");
    active.setRevokedAt(null);

    ResourceShare revoked = new ResourceShare();
    revoked.setOwnerId("user-1");
    revoked.setRelativePath("revoked.txt");
    revoked.setRevokedAt(NOW.minus(1, ChronoUnit.DAYS));

    when(resourceShareRepository.findByOwnerIdOrderByCreatedAtDesc("user-1"))
        .thenReturn(List.of(active, revoked));

    SavedSearchRequest req = new SavedSearchRequest();
    req.setName("Shared Items");
    req.setSharedOnly(true);

    SmartFolderDto sf = savedSearchService.createSmartFolder(owner, req);
    PageResponseDto<FolderContentItemDto> page =
        savedSearchService.getSmartFolderContent(owner, sf.getId(), 0, 10, null, true);

    assertEquals(1L, page.getTotalElements());
    assertEquals("shared.txt", page.getContent().get(0).getPath());
  }

  @Test
  void savedSearch_crossUserAccessAndInvalidFolderPath_rejected() {
    SavedSearch foreign = new SavedSearch();
    foreign.setId("ss-foreign");
    foreign.setOwnerId("other-user");
    foreign.setSmartFolder(true);
    foreign.setTags(List.of("secret"));
    store.put(foreign.getId(), foreign);

    assertThrows(
        ResourceNotFoundException.class,
        () -> savedSearchService.getSavedSearch("user-1", "ss-foreign"));
    assertThrows(
        ResourceNotFoundException.class,
        () -> savedSearchService.getSmartFolder("user-1", "ss-foreign"));
    assertThrows(
        ResourceNotFoundException.class,
        () -> savedSearchService.deleteSavedSearch("user-1", "ss-foreign"));

    SavedSearchRequest traversalReq = new SavedSearchRequest();
    traversalReq.setName("Traversal");
    traversalReq.setFolderPath("../../etc");
    traversalReq.setTags(List.of("any"));

    assertThrows(
        InvalidPathException.class, () -> savedSearchService.createSavedSearch(owner, traversalReq));
  }

  @Test
  void createSavedSearch_duplicateName_throws409Conflict() throws Exception {
    SavedSearch existing = new SavedSearch();
    existing.setId("ss-1");
    existing.setOwnerId("user-1");
    existing.setName("Important");
    existing.setNormalizedName("important");
    when(savedSearchRepository.findByOwnerIdAndNormalizedName("user-1", "important"))
        .thenReturn(Optional.of(existing));

    SavedSearchRequest req = new SavedSearchRequest();
    req.setName("important");
    req.setTags(List.of("important"));

    assertThrows(
        ResourceAlreadyExistsException.class,
        () -> savedSearchService.createSavedSearch(owner, req));
  }

  private static Tag tag(String id, String name) {
    Tag t = new Tag();
    t.setId(id);
    t.setOwnerId("user-1");
    t.setName(name);
    t.setNormalizedName(name.toLowerCase());
    t.setCreatedAt(NOW);
    t.setUpdatedAt(NOW);
    return t;
  }

  private static ResourceTag link(String id, String tagId, String path) {
    ResourceTag rt = new ResourceTag();
    rt.setId(id);
    rt.setOwnerId("user-1");
    rt.setTagId(tagId);
    rt.setRelativePath(path);
    rt.setResourceType(SharedResourceType.FILE);
    rt.setCreatedAt(NOW);
    return rt;
  }
}
