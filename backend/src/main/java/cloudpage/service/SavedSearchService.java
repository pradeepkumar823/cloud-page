package cloudpage.service;

import cloudpage.dto.FolderContentItemDto;
import cloudpage.dto.PageResponseDto;
import cloudpage.dto.SavedSearchDto;
import cloudpage.dto.SavedSearchRequest;
import cloudpage.dto.SearchFilter;
import cloudpage.dto.SearchResult;
import cloudpage.dto.SmartFolderDto;
import cloudpage.exceptions.InvalidPathException;
import cloudpage.exceptions.ResourceAlreadyExistsException;
import cloudpage.exceptions.ResourceNotFoundException;
import cloudpage.model.SavedSearch;
import cloudpage.model.TagMatchMode;
import cloudpage.model.User;
import cloudpage.repository.SavedSearchRepository;
import cloudpage.util.FileUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages persisted {@link SavedSearch} query definitions and virtual {@link SmartFolderDto} views.
 * Smart folders are evaluated dynamically from the user's storage root and never create physical
 * directories on disk.
 */
@Service
public class SavedSearchService {

  private final SavedSearchRepository savedSearchRepository;
  private final FolderService folderService;
  private final Clock clock;

  @Autowired
  public SavedSearchService(
      SavedSearchRepository savedSearchRepository, FolderService folderService) {
    this(savedSearchRepository, folderService, Clock.systemUTC());
  }

  SavedSearchService(
      SavedSearchRepository savedSearchRepository, FolderService folderService, Clock clock) {
    this.savedSearchRepository = savedSearchRepository;
    this.folderService = folderService;
    this.clock = clock;
  }

  public SavedSearchDto createSavedSearch(User owner, SavedSearchRequest request)
      throws IOException {
    return createDefinition(owner, request, false);
  }

  public SmartFolderDto createSmartFolder(User owner, SavedSearchRequest request)
      throws IOException {
    SavedSearchDto created = createDefinition(owner, request, true);
    return toSmartFolderDto(created);
  }

  public List<SavedSearchDto> listSavedSearches(String ownerId) {
    return savedSearchRepository.findByOwnerIdOrderByUpdatedAtDesc(ownerId).stream()
        .map(SavedSearchService::toSavedSearchDto)
        .collect(Collectors.toList());
  }

  public List<SmartFolderDto> listSmartFolders(String ownerId) {
    return savedSearchRepository.findByOwnerIdAndSmartFolderTrueOrderByNameAsc(ownerId).stream()
        .map(SavedSearchService::toSavedSearchDto)
        .map(SavedSearchService::toSmartFolderDto)
        .collect(Collectors.toList());
  }

  public SavedSearchDto getSavedSearch(String ownerId, String id) {
    return toSavedSearchDto(findOwned(ownerId, id));
  }

  public SmartFolderDto getSmartFolder(String ownerId, String id) {
    SavedSearch search = findOwnedSmartFolder(ownerId, id);
    return toSmartFolderDto(toSavedSearchDto(search));
  }

  @Transactional
  public SavedSearchDto updateSavedSearch(User owner, String id, SavedSearchRequest request)
      throws IOException {
    if (request == null) {
      throw new IllegalArgumentException("Request body must not be null");
    }
    SavedSearch existing = findOwned(owner.getId(), id);
    applyUpdates(owner, existing, request, request.getSmartFolder());
    return toSavedSearchDto(savedSearchRepository.save(existing));
  }

  @Transactional
  public SmartFolderDto updateSmartFolder(User owner, String id, SavedSearchRequest request)
      throws IOException {
    if (request == null) {
      throw new IllegalArgumentException("Request body must not be null");
    }
    SavedSearch existing = findOwnedSmartFolder(owner.getId(), id);
    applyUpdates(owner, existing, request, Boolean.TRUE);
    return toSmartFolderDto(toSavedSearchDto(savedSearchRepository.save(existing)));
  }

  @Transactional
  public void deleteSavedSearch(String ownerId, String id) {
    SavedSearch existing = findOwned(ownerId, id);
    savedSearchRepository.delete(existing);
  }

  @Transactional
  public void deleteSmartFolder(String ownerId, String id) {
    SavedSearch existing = findOwnedSmartFolder(ownerId, id);
    savedSearchRepository.delete(existing);
  }

  public List<SearchResult> executeSavedSearch(
      User owner, String id, int maxResults, int minScore) throws IOException {
    if (maxResults <= 0) {
      throw new IllegalArgumentException("maxResults must be greater than 0");
    }
    int validatedMinScore = Math.max(0, Math.min(100, minScore));
    SavedSearch search = findOwned(owner.getId(), id);
    SearchFilter filter = toSearchFilter(search);
    return folderService.searchInFolder(
        owner.getId(),
        owner.getRootFolderPath(),
        search.getFolderPath(),
        search.getQuery(),
        maxResults,
        validatedMinScore,
        filter);
  }

  public PageResponseDto<FolderContentItemDto> getSmartFolderContent(
      User owner,
      String smartFolderId,
      int page,
      int size,
      String sortOverride,
      boolean includeDirectorySizes)
      throws IOException {
    if (page < 0) {
      throw new IllegalArgumentException("page must be greater than or equal to 0");
    }
    if (size <= 0) {
      throw new IllegalArgumentException("size must be greater than 0");
    }

    SavedSearch smartFolder = findOwnedSmartFolder(owner.getId(), smartFolderId);
    SearchFilter filter = toSearchFilter(smartFolder);

    List<SearchResult> matches =
        folderService.searchInFolder(
            owner.getId(),
            owner.getRootFolderPath(),
            smartFolder.getFolderPath(),
            smartFolder.getQuery(),
            Integer.MAX_VALUE,
            0,
            filter);

    Path rootReal = Paths.get(owner.getRootFolderPath()).toRealPath().normalize();
    List<FolderContentItemDto> items =
        matches.stream()
            .map(match -> toContentItem(rootReal, match, includeDirectorySizes))
            .collect(Collectors.toList());

    if (sortOverride != null && !sortOverride.isBlank()) {
      applyContentSorting(items, sortOverride);
    }

    long totalElements = items.size();
    int totalPages = (int) Math.ceil(totalElements / (double) size);
    int fromIndex = page * size;
    int toIndex = Math.min(fromIndex + size, items.size());
    List<FolderContentItemDto> pageContent =
        fromIndex >= items.size() ? List.of() : items.subList(fromIndex, toIndex);

    return new PageResponseDto<>(pageContent, totalElements, totalPages, page);
  }

  private SavedSearchDto createDefinition(
      User owner, SavedSearchRequest request, boolean forceSmartFolder) throws IOException {
    if (request == null) {
      throw new IllegalArgumentException("Request body must not be null");
    }
    String cleanName = normalizeName(request.getName());
    String normalized = cleanName.toLowerCase(Locale.ROOT);

    if (savedSearchRepository
        .findByOwnerIdAndNormalizedName(owner.getId(), normalized)
        .isPresent()) {
      throw new ResourceAlreadyExistsException("Saved search already exists: " + cleanName);
    }

    Instant now = clock.instant();
    SavedSearch entity = new SavedSearch();
    entity.setId(UUID.randomUUID().toString());
    entity.setOwnerId(owner.getId());
    entity.setName(cleanName);
    entity.setNormalizedName(normalized);
    entity.setSmartFolder(forceSmartFolder || Boolean.TRUE.equals(request.getSmartFolder()));
    entity.setFolderPath(normalizeFolderPath(owner.getRootFolderPath(), request.getFolderPath()));
    entity.setQuery(normalizeOptionalText(request.getQuery()));
    entity.setTags(normalizeTags(request.getTags()));
    entity.setTagMatchMode(
        request.getTagMatchMode() == null ? TagMatchMode.ALL : request.getTagMatchMode());
    entity.setType(normalizeType(request.getType()));
    entity.setMimeType(normalizeOptionalText(request.getMimeType()));
    validateBounds(request.getMinSize(), request.getMaxSize(), request.getModifiedWithinDays());
    entity.setMinSize(request.getMinSize());
    entity.setMaxSize(request.getMaxSize());
    entity.setModifiedWithinDays(request.getModifiedWithinDays());
    entity.setModifiedAfter(request.getModifiedAfter());
    entity.setModifiedBefore(request.getModifiedBefore());
    entity.setSharedOnly(request.getSharedOnly());
    entity.setSortBy(normalizeOptionalText(request.getSortBy()));
    entity.setAscending(Boolean.TRUE.equals(request.getAscending()));
    entity.setCreatedAt(now);
    entity.setUpdatedAt(now);

    validateHasAtLeastOneCriterion(entity);
    return toSavedSearchDto(savedSearchRepository.save(entity));
  }

  private void applyUpdates(
      User owner, SavedSearch entity, SavedSearchRequest request, Boolean smartFolderOverride)
      throws IOException {
    if (request.getName() != null) {
      String cleanName = normalizeName(request.getName());
      String normalized = cleanName.toLowerCase(Locale.ROOT);
      savedSearchRepository
          .findByOwnerIdAndNormalizedName(owner.getId(), normalized)
          .filter(other -> !other.getId().equals(entity.getId()))
          .ifPresent(
              other -> {
                throw new ResourceAlreadyExistsException(
                    "Saved search already exists: " + cleanName);
              });
      entity.setName(cleanName);
      entity.setNormalizedName(normalized);
    }

    if (smartFolderOverride != null) {
      entity.setSmartFolder(smartFolderOverride);
    }
    if (request.getFolderPath() != null) {
      entity.setFolderPath(normalizeFolderPath(owner.getRootFolderPath(), request.getFolderPath()));
    }
    if (request.getQuery() != null) {
      entity.setQuery(normalizeOptionalText(request.getQuery()));
    }
    if (request.getTags() != null) {
      entity.setTags(normalizeTags(request.getTags()));
    }
    if (request.getTagMatchMode() != null) {
      entity.setTagMatchMode(request.getTagMatchMode());
    }
    if (request.getType() != null) {
      entity.setType(normalizeType(request.getType()));
    }
    if (request.getMimeType() != null) {
      entity.setMimeType(normalizeOptionalText(request.getMimeType()));
    }
    Long minSize = request.getMinSize() != null ? request.getMinSize() : entity.getMinSize();
    Long maxSize = request.getMaxSize() != null ? request.getMaxSize() : entity.getMaxSize();
    Integer withinDays =
        request.getModifiedWithinDays() != null
            ? request.getModifiedWithinDays()
            : entity.getModifiedWithinDays();
    validateBounds(minSize, maxSize, withinDays);
    entity.setMinSize(minSize);
    entity.setMaxSize(maxSize);
    entity.setModifiedWithinDays(withinDays);

    if (request.getModifiedAfter() != null) {
      entity.setModifiedAfter(request.getModifiedAfter());
    }
    if (request.getModifiedBefore() != null) {
      entity.setModifiedBefore(request.getModifiedBefore());
    }
    if (request.getSharedOnly() != null) {
      entity.setSharedOnly(request.getSharedOnly());
    }
    if (request.getSortBy() != null) {
      entity.setSortBy(normalizeOptionalText(request.getSortBy()));
    }
    if (request.getAscending() != null) {
      entity.setAscending(request.getAscending());
    }
    entity.setUpdatedAt(clock.instant());
    validateHasAtLeastOneCriterion(entity);
  }

  private SearchFilter toSearchFilter(SavedSearch search) {
    SearchFilter filter = new SearchFilter();
    filter.setType(search.getType());
    filter.setMimeType(search.getMimeType());
    filter.setMinSize(search.getMinSize());
    filter.setMaxSize(search.getMaxSize());
    Long effectiveModifiedAfter = search.getModifiedAfter();
    if (search.getModifiedWithinDays() != null) {
      long cutoff =
          clock.instant().minus(Duration.ofDays(search.getModifiedWithinDays())).toEpochMilli();
      effectiveModifiedAfter =
          effectiveModifiedAfter == null ? cutoff : Math.max(effectiveModifiedAfter, cutoff);
    }
    filter.setModifiedAfter(effectiveModifiedAfter);
    filter.setModifiedBefore(search.getModifiedBefore());
    filter.setModifiedWithinDays(search.getModifiedWithinDays());
    filter.setTags(search.getTags() == null ? List.of() : new ArrayList<>(search.getTags()));
    filter.setTagMatchMode(search.getTagMatchMode());
    filter.setSharedOnly(search.getSharedOnly());
    filter.setSortBy(search.getSortBy());
    filter.setAscending(search.isAscending());
    return filter;
  }

  private FolderContentItemDto toContentItem(
      Path rootReal, SearchResult match, boolean includeDirectorySizes) {
    boolean isDir = "folder".equalsIgnoreCase(match.getType());
    long sizeValue;
    if (!isDir) {
      sizeValue = match.getSize() == null ? 0L : match.getSize();
    } else if (includeDirectorySizes) {
      try {
        sizeValue = folderService.getDirectorySize(rootReal.toString(), match.getPath());
      } catch (IOException | RuntimeException e) {
        sizeValue = -1L;
      }
    } else {
      sizeValue = -1L;
    }

    return new FolderContentItemDto(
        match.getName(),
        match.getPath(),
        isDir,
        sizeValue,
        match.getMimeType(),
        match.getLastModifiedAt() == null ? 0L : match.getLastModifiedAt(),
        false,
        null,
        false,
        match.getTags() == null ? List.of() : match.getTags());
  }

  private void applyContentSorting(List<FolderContentItemDto> items, String sort) {
    String[] parts = sort.split(",");
    String sortField = parts.length > 0 && !parts[0].isBlank() ? parts[0].trim() : "name";
    boolean ascending = parts.length <= 1 || !"desc".equalsIgnoreCase(parts[1].trim());

    Comparator<FolderContentItemDto> comparator =
        switch (sortField) {
          case "size" -> Comparator.comparingLong(FolderContentItemDto::getSize);
          case "lastModifiedAt" ->
              Comparator.comparingLong(FolderContentItemDto::getLastModifiedAt);
          default ->
              Comparator.comparing(FolderContentItemDto::getName, String.CASE_INSENSITIVE_ORDER);
        };
    if (!ascending) {
      comparator = comparator.reversed();
    }
    comparator = comparator.thenComparing(FolderContentItemDto::getName);
    items.sort(comparator);
  }

  private SavedSearch findOwned(String ownerId, String id) {
    return savedSearchRepository
        .findByIdAndOwnerId(id, ownerId)
        .orElseThrow(() -> new ResourceNotFoundException("SavedSearch", "id", id));
  }

  private SavedSearch findOwnedSmartFolder(String ownerId, String id) {
    SavedSearch search =
        savedSearchRepository
            .findByIdAndOwnerId(id, ownerId)
            .orElseThrow(() -> new ResourceNotFoundException("SmartFolder", "id", id));
    if (!search.isSmartFolder()) {
      throw new ResourceNotFoundException("SmartFolder", "id", id);
    }
    return search;
  }

  private static String normalizeName(String rawName) {
    if (rawName == null || rawName.isBlank()) {
      throw new IllegalArgumentException("Saved search name must not be blank");
    }
    String clean = rawName.trim();
    if (clean.length() > 128) {
      throw new IllegalArgumentException("Saved search name must be at most 128 characters");
    }
    return clean;
  }

  private static String normalizeFolderPath(String rootPath, String rawFolderPath)
      throws IOException {
    if (rawFolderPath == null || rawFolderPath.isBlank()) {
      return "";
    }
    Path candidate;
    try {
      candidate = Paths.get(rawFolderPath.trim());
    } catch (java.nio.file.InvalidPathException e) {
      throw new InvalidPathException("Invalid folder path: " + rawFolderPath);
    }
    if (candidate.isAbsolute()) {
      throw new InvalidPathException("Absolute paths are not allowed: " + rawFolderPath);
    }
    Path normalized = candidate.normalize();
    FileUtils.rejectTrashPath(normalized);

    Path rootReal = Paths.get(rootPath).toRealPath().normalize();
    Path resolved =
        FileUtils.validateAndResolvePathWithinRoot(
            rootReal, rootReal.resolve(normalized).normalize());
    if (!Files.exists(resolved) || !Files.isDirectory(resolved)) {
      throw new InvalidPathException("Folder does not exist or is not a directory: " + rawFolderPath);
    }
    String relative = rootReal.relativize(resolved).toString().replace('\\', '/');
    return ".".equals(relative) ? "" : relative;
  }

  private static String normalizeOptionalText(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    return value.trim();
  }

  private static String normalizeType(String type) {
    if (type == null || type.isBlank()) {
      return null;
    }
    String clean = type.trim().toLowerCase(Locale.ROOT);
    if (!"file".equals(clean) && !"folder".equals(clean)) {
      throw new IllegalArgumentException("type must be 'file' or 'folder'");
    }
    return clean;
  }

  private static List<String> normalizeTags(List<String> rawTags) {
    if (rawTags == null || rawTags.isEmpty()) {
      return new ArrayList<>();
    }
    Set<String> seenLower = new LinkedHashSet<>();
    List<String> result = new ArrayList<>();
    for (String raw : rawTags) {
      if (raw == null || raw.isBlank()) {
        continue;
      }
      String clean = TagService.normalizeDisplayName(raw);
      if (seenLower.add(TagService.toNormalizedName(clean))) {
        result.add(clean);
      }
    }
    return result;
  }

  private static void validateBounds(Long minSize, Long maxSize, Integer modifiedWithinDays) {
    if (minSize != null && minSize < 0) {
      throw new IllegalArgumentException("minSize must be non-negative");
    }
    if (maxSize != null && maxSize < 0) {
      throw new IllegalArgumentException("maxSize must be non-negative");
    }
    if (minSize != null && maxSize != null && minSize > maxSize) {
      throw new IllegalArgumentException("minSize cannot exceed maxSize");
    }
    if (modifiedWithinDays != null && modifiedWithinDays <= 0) {
      throw new IllegalArgumentException("modifiedWithinDays must be greater than 0");
    }
  }

  private static void validateHasAtLeastOneCriterion(SavedSearch entity) {
    boolean hasQuery = entity.getQuery() != null && !entity.getQuery().isBlank();
    boolean hasTags = entity.getTags() != null && !entity.getTags().isEmpty();
    boolean hasMetadata =
        entity.getType() != null
            || entity.getMimeType() != null
            || entity.getMinSize() != null
            || entity.getMaxSize() != null
            || entity.getModifiedWithinDays() != null
            || entity.getModifiedAfter() != null
            || entity.getModifiedBefore() != null
            || Boolean.TRUE.equals(entity.getSharedOnly());
    if (!hasQuery && !hasTags && !hasMetadata) {
      throw new IllegalArgumentException(
          "Saved search must specify at least a query, tag filter, or metadata filter");
    }
  }

  private static SavedSearchDto toSavedSearchDto(SavedSearch entity) {
    return new SavedSearchDto(
        entity.getId(),
        entity.getName(),
        entity.isSmartFolder(),
        entity.getFolderPath(),
        entity.getQuery(),
        entity.getTags() == null ? List.of() : List.copyOf(entity.getTags()),
        entity.getTagMatchMode(),
        entity.getType(),
        entity.getMimeType(),
        entity.getMinSize(),
        entity.getMaxSize(),
        entity.getModifiedWithinDays(),
        entity.getModifiedAfter(),
        entity.getModifiedBefore(),
        entity.getSharedOnly(),
        entity.getSortBy(),
        entity.isAscending(),
        entity.getCreatedAt(),
        entity.getUpdatedAt());
  }

  private static SmartFolderDto toSmartFolderDto(SavedSearchDto dto) {
    return new SmartFolderDto(
        dto.getId(),
        dto.getName(),
        dto.getFolderPath(),
        dto.getQuery(),
        dto.getTags(),
        dto.getTagMatchMode(),
        dto.getType(),
        dto.getMimeType(),
        dto.getMinSize(),
        dto.getMaxSize(),
        dto.getModifiedWithinDays(),
        dto.getModifiedAfter(),
        dto.getModifiedBefore(),
        dto.getSharedOnly(),
        dto.getSortBy(),
        dto.isAscending(),
        dto.getCreatedAt(),
        dto.getUpdatedAt());
  }
}
