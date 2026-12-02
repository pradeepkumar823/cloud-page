package cloudpage.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import cloudpage.dto.ResourceTagsResponseDto;
import cloudpage.dto.TagDto;
import cloudpage.exceptions.InvalidPathException;
import cloudpage.exceptions.ResourceAlreadyExistsException;
import cloudpage.exceptions.ResourceNotFoundException;
import cloudpage.model.SharedResourceType;
import cloudpage.model.User;
import cloudpage.ratelimit.RateLimitFilter;
import cloudpage.security.JwtAuthFilter;
import cloudpage.security.JwtUtil;
import cloudpage.service.TagService;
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

@WebMvcTest(TagController.class)
@AutoConfigureMockMvc(addFilters = false)
class TagControllerTest {

  private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TagService tagService;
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
  void createTag_returns201() throws Exception {
    when(tagService.createTag(eq("user-1"), any()))
        .thenReturn(new TagDto("t1", "university", "#2563eb", 0L, NOW, NOW));

    mockMvc
        .perform(
            post("/api/tags")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"university\",\"color\":\"#2563eb\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.id").value("t1"))
        .andExpect(jsonPath("$.name").value("university"));
  }

  @Test
  void createTag_duplicate_returns409() throws Exception {
    when(tagService.createTag(eq("user-1"), any()))
        .thenThrow(new ResourceAlreadyExistsException("Tag already exists"));

    mockMvc
        .perform(
            post("/api/tags")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"university\"}"))
        .andExpect(status().isConflict());
  }

  @Test
  void renameAndDeleteTag_endpointsWorkAndReturn404WhenMissing() throws Exception {
    when(tagService.renameOrUpdateTag(eq("user-1"), eq("t1"), any()))
        .thenReturn(new TagDto("t1", "academic", null, 2L, NOW, NOW));
    doThrow(new ResourceNotFoundException("Tag", "id", "missing"))
        .when(tagService)
        .deleteTag("user-1", "missing");

    mockMvc
        .perform(
            patch("/api/tags/t1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"academic\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("academic"));

    mockMvc.perform(delete("/api/tags/t1")).andExpect(status().isNoContent());
    mockMvc.perform(delete("/api/tags/missing")).andExpect(status().isNotFound());
  }

  @Test
  void assignRemoveAndFetchResourceTags() throws Exception {
    TagDto dto = new TagDto("t1", "university", null, 0L, NOW, NOW);
    when(tagService.assignTags(eq(testUser), any()))
        .thenReturn(
            new ResourceTagsResponseDto("docs/thesis.pdf", SharedResourceType.FILE, List.of(dto)));
    when(tagService.removeTags(eq(testUser), any()))
        .thenReturn(
            new ResourceTagsResponseDto("docs/thesis.pdf", SharedResourceType.FILE, List.of()));
    when(tagService.getTagsForResource(testUser, "../evil"))
        .thenThrow(new InvalidPathException("Path traversal attempt detected"));

    mockMvc
        .perform(
            post("/api/tags/assign")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"path\":\"docs/thesis.pdf\",\"tagNames\":[\"university\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.path").value("docs/thesis.pdf"))
        .andExpect(jsonPath("$.tags[0].name").value("university"));

    mockMvc
        .perform(
            post("/api/tags/remove")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"path\":\"docs/thesis.pdf\",\"tagNames\":[\"university\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tags.length()").value(0));

    mockMvc
        .perform(get("/api/tags/resource").param("path", "../evil"))
        .andExpect(status().isBadRequest());
  }
}
