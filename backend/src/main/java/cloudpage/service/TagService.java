package cloudpage.service;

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
import cloudpage.util.FileUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages user-defined tags and their associations with files and folders. Every operation is
 * strictly scoped to the authenticated owner and confines resource paths within the owner's root.
 */
@Service
public class TagService {

  private final TagRepository tagRepository;
  private final ResourceTagRepository resourceTagRepository;
  private final SavedSearchRepository savedSearchRepository;
  private final Clock clock;

  @Autowired
  public TagService(
      TagRepository tagRepository,
      ResourceTagRepository resourceTagRepository,
      SavedSearchRepository savedSearchRepository) {
    this(tagRepository, resourceTagRepository, savedSearchRepository, Clock.systemUTC());
  }

  TagService(
      TagRepository tagRepository,
      ResourceTagRepository resourceTagRepository,
      SavedSearchRepository savedSearchRepository,
      Clock clock) {
    this.tagRepository = tagRepository;
    this.resourceTagRepository = resourceTagRepository;
    this.savedSearchRepository = savedSearchRepository;
    this.clock = clock;
  }

  public TagDto createTag(String ownerId, CreateTagRequest request) {
    if (request == null) {
      throw new IllegalArgumentException("Request body must not be null");
    }
    String cleanName = normalizeDisplayName(request.getName());
    String normalized = toNormalizedName(cleanName);

    if (tagRepository.findByOwnerIdAndNormalizedName(ownerId, normalized).isPresent()) {
      throw new ResourceAlreadyExistsException("Tag already exists: " + cleanName);
    }

    Instant now = clock.instant();
    Tag tag = new Tag();
    tag.setId(UUID.randomUUID().toString());
    tag.setOwnerId(ownerId);
    tag.setName(cleanName);
    tag.setNormalizedName(normalized);
    tag.setColor(normalizeColor(request.getColor()));
    tag.setCreatedAt(now);
    tag.setUpdatedAt(now);

    Tag saved = tagRepository.save(tag);
    return toTagDto(saved, 0L);
  }

  public List<TagDto> listTags(String ownerId) {
    List<Tag> tags = tagRepository.findByOwnerIdOrderByNameAsc(ownerId);
    if (tags.isEmpty()) {
      return List.of();
    }
    Map<String, Long> counts =
        resourceTagRepository.findByOwnerId(ownerId).stream()
            .collect(Collectors.groupingBy(ResourceTag::getTagId, Collectors.counting()));
    return tags.stream()
        .map(tag -> toTagDto(tag, counts.getOrDefault(tag.getId(), 0L)))
        .collect(Collectors.toList());
  }

  @Transactional
  public TagDto renameOrUpdateTag(String ownerId, String tagId, UpdateTagRequest request) {
    if (request == null) {
      throw new IllegalArgumentException("Request body must not be null");
    }
    Tag tag =
        tagRepository
            .findByIdAndOwnerId(tagId, ownerId)
            .orElseThrow(() -> new ResourceNotFoundException("Tag", "id", tagId));

    String oldNormalized = tag.getNormalizedName();
    boolean renamed = false;

    if (request.getName() != null) {
      String cleanName = normalizeDisplayName(request.getName());
      String newNormalized = toNormalizedName(cleanName);
      tagRepository
          .findByOwnerIdAndNormalizedName(ownerId, newNormalized)
          .filter(existing -> !existing.getId().equals(tagId))
          .ifPresent(
              existing -> {
                throw new ResourceAlreadyExistsException("Tag already exists: " + cleanName);
              });
      renamed = !oldNormalized.equals(newNormalized);
      tag.setName(cleanName);
      tag.setNormalizedName(newNormalized);
    }

    if (request.getColor() != null) {
      tag.setColor(normalizeColor(request.getColor()));
    }

    tag.setUpdatedAt(clock.instant());
    Tag saved = tagRepository.save(tag);

    if (renamed) {
      syncSavedSearchesOnTagRename(ownerId, oldNormalized, saved.getName());
    }

    long count = resourceTagRepository.findByOwnerIdAndTagId(ownerId, tagId).size();
    return toTagDto(saved, count);
  }

  @Transactional
  public void deleteTag(String ownerId, String tagId) {
    Tag tag =
        tagRepository
            .findByIdAndOwnerId(tagId, ownerId)
            .orElseThrow(() -> new ResourceNotFoundException("Tag", "id", tagId));
    resourceTagRepository.deleteByOwnerIdAndTagId(ownerId, tagId);
    tagRepository.delete(tag);
  }

  @Transactional
  public ResourceTagsResponseDto assignTags(User owner, ResourceTagRequest request)
      throws IOException {
    if (request == null) {
      throw new IllegalArgumentException("Request body must not be null");
    }
    ResolvedResource resource = resolveExistingResource(owner.getRootFolderPath(), request.getPath());
    List<Tag> resolvedTags = resolveTagsForAssignment(owner.getId(), request);
    if (resolvedTags.isEmpty()) {
      throw new IllegalArgumentException("At least one tagId or tagName must be provided");
    }

    Set<String> existingTagIds =
        resourceTagRepository
            .findByOwnerIdAndRelativePath(owner.getId(), resource.relativePath())
            .stream()
            .map(ResourceTag::getTagId)
            .collect(Collectors.toSet());

    Instant now = clock.instant();
    List<ResourceTag> toSave = new ArrayList<>();
    for (Tag tag : resolvedTags) {
      if (existingTagIds.add(tag.getId())) {
        ResourceTag link = new ResourceTag();
        link.setId(UUID.randomUUID().toString());
        link.setOwnerId(owner.getId());
        link.setTagId(tag.getId());
        link.setRelativePath(resource.relativePath());
        link.setResourceType(resource.resourceType());
        link.setCreatedAt(now);
        toSave.add(link);
      }
    }
    if (!toSave.isEmpty()) {
      resourceTagRepository.saveAll(toSave);
    }

    return buildResourceTagsResponse(owner.getId(), resource.relativePath(), resource.resourceType());
  }

  @Transactional
  public ResourceTagsResponseDto removeTags(User owner, ResourceTagRequest request)
      throws IOException {
    if (request == null) {
      throw new IllegalArgumentException("Request body must not be null");
    }
    ResolvedResource resource =
        resolveResourceForRemoval(owner.getRootFolderPath(), request.getPath());
    List<Tag> tagsToRemove = resolveExistingTagsForRemoval(owner.getId(), request);
    if (tagsToRemove.isEmpty()) {
      throw new IllegalArgumentException("At least one tagId or tagName must be provided");
    }

    for (Tag tag : tagsToRemove) {
      resourceTagRepository.deleteByOwnerIdAndTagIdAndRelativePath(
          owner.getId(), tag.getId(), resource.relativePath());
    }

    return buildResourceTagsResponse(owner.getId(), resource.relativePath(), resource.resourceType());
  }

  public ResourceTagsResponseDto getTagsForResource(User owner, String path) throws IOException {
    ResolvedResource resource = resolveExistingResource(owner.getRootFolderPath(), path);
    return buildResourceTagsResponse(owner.getId(), resource.relativePath(), resource.resourceType());
  }

  public Map<String, List<String>> getTagNamesByRelativePath(
      String ownerId, Collection<String> relativePaths) {
    if (ownerId == null || relativePaths == null || relativePaths.isEmpty()) {
      return Collections.emptyMap();
    }
    List<String> normalizedPaths =
        relativePaths.stream()
            .filter(Objects::nonNull)
            .map(TagService::normalizeStoredRelativePath)
            .distinct()
            .collect(Collectors.toList());
    if (normalizedPaths.isEmpty()) {
      return Collections.emptyMap();
    }

    List<ResourceTag> links =
        resourceTagRepository.findByOwnerIdAndRelativePathIn(ownerId, normalizedPaths);
    return toSortedTagNamesMap(ownerId, links);
  }

  public Map<String, List<String>> getAllTagNamesByRelativePath(String ownerId) {
    if (ownerId == null) {
      return Collections.emptyMap();
    }
    List<ResourceTag> links = resourceTagRepository.findByOwnerId(ownerId);
    return toSortedTagNamesMap(ownerId, links);
  }

  public static boolean matchesTags(
      Collection<String> resourceTagNames,
      Collection<String> requiredTags,
      TagMatchMode mode) {
    if (requiredTags == null || requiredTags.isEmpty()) {
      return true;
    }
    Set<String> normalizedRequired = new LinkedHashSet<>();
    for (String tag : requiredTags) {
      if (tag != null && !tag.isBlank()) {
        String clean = tag.trim();
        if (clean.startsWith("#") && clean.length() > 1) {
          clean = clean.substring(1).trim();
        }
        if (!clean.isEmpty()) {
          normalizedRequired.add(clean.toLowerCase(Locale.ROOT));
        }
      }
    }
    if (normalizedRequired.isEmpty()) {
      return true;
    }
    if (resourceTagNames == null || resourceTagNames.isEmpty()) {
      return false;
    }

    Set<String> normalizedActual =
        resourceTagNames.stream()
            .filter(Objects::nonNull)
            .map(name -> name.trim().toLowerCase(Locale.ROOT))
            .collect(Collectors.toSet());

    TagMatchMode effectiveMode = mode == null ? TagMatchMode.ALL : mode;
    if (effectiveMode == TagMatchMode.ANY) {
      return normalizedRequired.stream().anyMatch(normalizedActual::contains);
    }
    return normalizedActual.containsAll(normalizedRequired);
  }

  @Transactional
  public void relocatePathTags(
      String ownerId, String oldRelativePath, String newRelativePath, boolean isDirectory) {
    if (ownerId == null || oldRelativePath == null || newRelativePath == null) {
      return;
    }
    String oldNorm = normalizeStoredRelativePath(oldRelativePath);
    String newNorm = normalizeStoredRelativePath(newRelativePath);
    if (oldNorm.isEmpty() || newNorm.isEmpty() || oldNorm.equals(newNorm)) {
      return;
    }

    List<ResourceTag> allLinks = resourceTagRepository.findByOwnerId(ownerId);
    List<ResourceTag> updated = new ArrayList<>();
    String oldPrefix = oldNorm + "/";
    for (ResourceTag link : allLinks) {
      if (link.getRelativePath().equals(oldNorm)) {
        link.setRelativePath(newNorm);
        updated.add(link);
      } else if (isDirectory && link.getRelativePath().startsWith(oldPrefix)) {
        link.setRelativePath(newNorm + "/" + link.getRelativePath().substring(oldPrefix.length()));
        updated.add(link);
      }
    }
    if (!updated.isEmpty()) {
      resourceTagRepository.saveAll(updated);
    }
  }

  @Transactional
  public void deletePathTags(String ownerId, String relativePath, boolean isDirectory) {
    if (ownerId == null || relativePath == null) {
      return;
    }
    String norm = normalizeStoredRelativePath(relativePath);
    if (norm.isEmpty()) {
      return;
    }
    if (!isDirectory) {
      resourceTagRepository.deleteByOwnerIdAndRelativePath(ownerId, norm);
      return;
    }
    String prefix = norm + "/";
    List<ResourceTag> toDelete =
        resourceTagRepository.findByOwnerId(ownerId).stream()
            .filter(
                link ->
                    link.getRelativePath().equals(norm) || link.getRelativePath().startsWith(prefix))
            .collect(Collectors.toList());
    if (!toDelete.isEmpty()) {
      resourceTagRepository.deleteAll(toDelete);
    }
  }

  private Map<String, List<String>> toSortedTagNamesMap(String ownerId, List<ResourceTag> links) {
    if (links.isEmpty()) {
      return Collections.emptyMap();
    }
    Set<String> tagIds = links.stream().map(ResourceTag::getTagId).collect(Collectors.toSet());
    Map<String, Tag> tagsById =
        tagRepository.findByOwnerIdAndIdIn(ownerId, tagIds).stream()
            .collect(Collectors.toMap(Tag::getId, Function.identity()));

    Map<String, List<String>> byPath = new HashMap<>();
    for (ResourceTag link : links) {
      Tag tag = tagsById.get(link.getTagId());
      if (tag != null) {
        byPath.computeIfAbsent(link.getRelativePath(), k -> new ArrayList<>()).add(tag.getName());
      }
    }
    byPath.values().forEach(names -> names.sort(String.CASE_INSENSITIVE_ORDER));
    return byPath;
  }

  private ResourceTagsResponseDto buildResourceTagsResponse(
      String ownerId, String relativePath, SharedResourceType resourceType) {
    List<ResourceTag> links =
        resourceTagRepository.findByOwnerIdAndRelativePath(ownerId, relativePath);
    if (links.isEmpty()) {
      return new ResourceTagsResponseDto(relativePath, resourceType, List.of());
    }
    Set<String> tagIds = links.stream().map(ResourceTag::getTagId).collect(Collectors.toSet());
    List<TagDto> tags =
        tagRepository.findByOwnerIdAndIdIn(ownerId, tagIds).stream()
            .sorted((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.getName(), b.getName()))
            .map(tag -> toTagDto(tag, 0L))
            .collect(Collectors.toList());
    return new ResourceTagsResponseDto(relativePath, resourceType, tags);
  }

  private List<Tag> resolveTagsForAssignment(String ownerId, ResourceTagRequest request) {
    Map<String, Tag> resolved = new LinkedHashMap<>();

    if (request.getTagIds() != null) {
      for (String rawId : request.getTagIds()) {
        if (rawId == null || rawId.isBlank()) {
          throw new IllegalArgumentException("Tag id must not be blank");
        }
        String tagId = rawId.trim();
        Tag tag =
            tagRepository
                .findByIdAndOwnerId(tagId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Tag", "id", tagId));
        resolved.put(tag.getId(), tag);
      }
    }

    if (request.getTagNames() != null) {
      for (String rawName : request.getTagNames()) {
        String cleanName = normalizeDisplayName(rawName);
        String normalized = toNormalizedName(cleanName);
        Tag tag =
            tagRepository
                .findByOwnerIdAndNormalizedName(ownerId, normalized)
                .orElseGet(() -> createTagEntity(ownerId, cleanName, normalized));
        resolved.put(tag.getId(), tag);
      }
    }

    return new ArrayList<>(resolved.values());
  }

  private List<Tag> resolveExistingTagsForRemoval(String ownerId, ResourceTagRequest request) {
    Map<String, Tag> resolved = new LinkedHashMap<>();

    if (request.getTagIds() != null) {
      for (String rawId : request.getTagIds()) {
        if (rawId == null || rawId.isBlank()) {
          throw new IllegalArgumentException("Tag id must not be blank");
        }
        String tagId = rawId.trim();
        Tag tag =
            tagRepository
                .findByIdAndOwnerId(tagId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Tag", "id", tagId));
        resolved.put(tag.getId(), tag);
      }
    }

    if (request.getTagNames() != null) {
      for (String rawName : request.getTagNames()) {
        String cleanName = normalizeDisplayName(rawName);
        String normalized = toNormalizedName(cleanName);
        tagRepository
            .findByOwnerIdAndNormalizedName(ownerId, normalized)
            .ifPresent(tag -> resolved.put(tag.getId(), tag));
      }
    }

    return new ArrayList<>(resolved.values());
  }

  private Tag createTagEntity(String ownerId, String cleanName, String normalized) {
    Instant now = clock.instant();
    Tag tag = new Tag();
    tag.setId(UUID.randomUUID().toString());
    tag.setOwnerId(ownerId);
    tag.setName(cleanName);
    tag.setNormalizedName(normalized);
    tag.setCreatedAt(now);
    tag.setUpdatedAt(now);
    return tagRepository.save(tag);
  }

  private void syncSavedSearchesOnTagRename(
      String ownerId, String oldNormalized, String newDisplayName) {
    List<SavedSearch> searches = savedSearchRepository.findByOwnerIdOrderByUpdatedAtDesc(ownerId);
    List<SavedSearch> modified = new ArrayList<>();
    for (SavedSearch search : searches) {
      if (search.getTags() == null || search.getTags().isEmpty()) {
        continue;
      }
      boolean changed = false;
      List<String> updatedTags = new ArrayList<>(search.getTags().size());
      Set<String> seen = new HashSet<>();
      for (String tagName : search.getTags()) {
        String normalized = toNormalizedName(normalizeDisplayName(tagName));
        String replacement = normalized.equals(oldNormalized) ? newDisplayName : tagName;
        if (!replacement.equals(tagName)) {
          changed = true;
        }
        if (seen.add(replacement.toLowerCase(Locale.ROOT))) {
          updatedTags.add(replacement);
        } else {
          changed = true;
        }
      }
      if (changed) {
        search.setTags(updatedTags);
        modified.add(search);
      }
    }
    if (!modified.isEmpty()) {
      savedSearchRepository.saveAll(modified);
    }
  }

  private ResolvedResource resolveExistingResource(String rootPath, String rawPath)
      throws IOException {
    ResolvedResource candidate = resolveResourceForRemoval(rootPath, rawPath);
    if (!Files.exists(candidate.resolvedPath())) {
      throw new ResourceNotFoundException("Resource", "path", candidate.relativePath());
    }
    return candidate;
  }

  private ResolvedResource resolveResourceForRemoval(String rootPath, String rawPath)
      throws IOException {
    if (rawPath == null || rawPath.isBlank()) {
      throw new InvalidPathException("Path must not be empty");
    }
    Path candidateRelative;
    try {
      candidateRelative = Paths.get(rawPath.trim());
    } catch (java.nio.file.InvalidPathException e) {
      throw new InvalidPathException("Invalid path: " + rawPath);
    }
    if (candidateRelative.isAbsolute()) {
      throw new InvalidPathException("Absolute paths are not allowed: " + rawPath);
    }

    Path normalizedRelative = candidateRelative.normalize();
    FileUtils.rejectTrashPath(normalizedRelative);

    Path rootReal = Paths.get(rootPath).toRealPath().normalize();
    Path resolved =
        FileUtils.validateAndResolvePathWithinRoot(
            rootReal, rootReal.resolve(normalizedRelative).normalize());

    if (resolved.equals(rootReal)) {
      throw new InvalidPathException("Cannot tag the root folder itself");
    }

    String relativePath = rootReal.relativize(resolved).toString().replace('\\', '/');
    SharedResourceType type =
        Files.isDirectory(resolved) ? SharedResourceType.FOLDER : SharedResourceType.FILE;
    return new ResolvedResource(resolved, relativePath, type);
  }

  public static String normalizeDisplayName(String rawName) {
    if (rawName == null) {
      throw new IllegalArgumentException("Tag name must not be blank");
    }
    String clean = rawName.trim();
    if (clean.startsWith("#")) {
      clean = clean.substring(1).trim();
    }
    if (clean.isEmpty()) {
      throw new IllegalArgumentException("Tag name must not be blank");
    }
    if (clean.length() > 64) {
      throw new IllegalArgumentException("Tag name must be at most 64 characters");
    }
    return clean;
  }

  public static String toNormalizedName(String displayName) {
    return displayName.toLowerCase(Locale.ROOT);
  }

  private static String normalizeColor(String rawColor) {
    if (rawColor == null || rawColor.isBlank()) {
      return null;
    }
    String clean = rawColor.trim();
    if (clean.length() > 32) {
      throw new IllegalArgumentException("Tag color must be at most 32 characters");
    }
    return clean;
  }

  private static String normalizeStoredRelativePath(String path) {
    String clean = path.trim().replace('\\', '/');
    while (clean.startsWith("/")) {
      clean = clean.substring(1);
    }
    while (clean.endsWith("/") && clean.length() > 1) {
      clean = clean.substring(0, clean.length() - 1);
    }
    return ".".equals(clean) ? "" : clean;
  }

  private static TagDto toTagDto(Tag tag, long resourceCount) {
    return new TagDto(
        tag.getId(),
        tag.getName(),
        tag.getColor(),
        resourceCount,
        tag.getCreatedAt(),
        tag.getUpdatedAt());
  }

  private record ResolvedResource(
      Path resolvedPath, String relativePath, SharedResourceType resourceType) {}
}
