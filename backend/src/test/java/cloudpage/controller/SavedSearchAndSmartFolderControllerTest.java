package cloudpage.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cloudpage.dto.FolderContentItemDto;
import cloudpage.dto.PageResponseDto;
import cloudpage.dto.SavedSearchDto;
import cloudpage.dto.SearchResult;
import cloudpage.dto.SmartFolderDto;
import cloudpage.exceptions.ResourceNotFoundException;
import cloudpage.model.TagMatchMode;
import cloudpage.model.User;
import cloudpage.ratelimit.RateLimitFilter;
import cloudpage.security.JwtAuthFilter;
import cloudpage.security.JwtUtil;
import cloudpage.service.SavedSearchService;
import cloudpage.service.UserService;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({SavedSearchController.class, SmartFolderController.class})
@AutoConfigureMockMvc(addFilters = false)
class SavedSearchAndSmartFolderControllerTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private SavedSearchService savedSearchService;
  @MockitoBean private UserService userService;
  @MockitoBean private JwtAuthFilter jwtAuthFilter;
  @MockitoBean private JwtUtil jwtUtil;
  @MockitoBean private RateLimitFilter rateLimitFilter;

  @TempDir Path tempDir;

  private User testUser;

  @BeforeEach
  void setUp() {
    testUser = new User();
    testUser.setId("user-1");
    testUser.setUsername("alice");
    testUser.setRootFolderPath(tempDir.toString());
    when(userService.getCurrentUser()).thenReturn(testUser);
  }

  @Test
  void savedSearchLifecycleAndExecute() throws Exception {
    SavedSearchDto dto =
        new SavedSearchDto(
            "ss-1",
            "University Security",
            false,
            "",
            null,
            List.of("university", "security"),
            TagMatchMode.ALL,
            "file",
            "application/pdf",
            null,
            null,
            30,
            null,
            null,
            null,
            "lastModified",
            false,
            NOW,
            NOW);

    when(savedSearchService.createSavedSearch(eq(testUser), any())).thenReturn(dto);
    when(savedSearchService.listSavedSearches("user-1")).thenReturn(List.of(dto));
    when(savedSearchService.executeSavedSearch(testUser, "ss-1", 50, 60))
        .thenReturn(
            List.of(
                new SearchResult(
                    "thesis.pdf",
                    "uni/thesis.pdf",
                    "file",
                    1024L,
                    "application/pdf",
                    NOW.toEpochMilli(),
                    100,
                    List.of("security", "university"))));

    mockMvc
        .perform(
            post("/api/saved-searches")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"University Security\",\"tags\":[\"university\",\"security\"],\"mimeType\":\"application/pdf\",\"modifiedWithinDays\":30}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("ss-1"));

    mockMvc
        .perform(get("/api/saved-searches"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].name").value("University Security"));

    mockMvc
        .perform(get("/api/saved-searches/ss-1/execute"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].path").value("uni/thesis.pdf"))
        .andExpect(jsonPath("$[0].tags[0]").value("security"));
  }

  @Test
  void smartFolderLifecycleAndVirtualContent() throws Exception {
    SmartFolderDto sf =
        new SmartFolderDto(
            "sf-1",
            "Important",
            "",
            null,
            List.of("important"),
            TagMatchMode.ALL,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            NOW,
            NOW);

    FolderContentItemDto item =
        new FolderContentItemDto(
            "thesis.pdf",
            "uni/thesis.pdf",
            false,
            512L,
            "application/pdf",
            NOW.toEpochMilli(),
            false,
            null,
            false,
            List.of("important"));

    when(savedSearchService.createSmartFolder(eq(testUser), any())).thenReturn(sf);
    when(savedSearchService.getSmartFolderContent(testUser, "sf-1", 0, 50, null, true))
        .thenReturn(new PageResponseDto<>(List.of(item), 1L, 1, 0));
    when(savedSearchService.getSmartFolder("user-1", "missing"))
        .thenThrow(new ResourceNotFoundException("SmartFolder", "id", "missing"));

    mockMvc
        .perform(
            post("/api/smart-folders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Important\",\"tags\":[\"important\"]}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("sf-1"));

    mockMvc
        .perform(get("/api/smart-folders/sf-1/content"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content[0].path").value("uni/thesis.pdf"))
        .andExpect(jsonPath("$.content[0].tags[0]").value("important"));

    mockMvc.perform(get("/api/smart-folders/missing")).andExpect(status().isNotFound());
  }
}
