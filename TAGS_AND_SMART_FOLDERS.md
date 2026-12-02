# Tags, Saved Searches, and Smart Folders

Backend implementation for user-managed metadata **tags**, persisted **saved searches**, and virtual **smart folders** in Cloud Page, enabling cross-cutting organization and query-backed views without moving, copying, or creating physical directories on disk.

---

## Table of Contents

- [Implemented Files](#implemented-files)
- [1. Tags API (`/api/tags`)](#1-tags-api-apitags)
- [2. Saved Searches API (`/api/saved-searches`)](#2-saved-searches-api-apisaved-searches)
- [3. Smart Folders API (`/api/smart-folders`)](#3-smart-folders-api-apismart-folders)
- [4. Folder Listing & Search Filtering (`/api/folders`)](#4-folder-listing--search-filtering-apifolders)
- [Authorization & Path Safety Rules](#authorization--path-safety-rules)
- [Tag Lifecycle Sync on Move & Delete](#tag-lifecycle-sync-on-move--delete)
- [Tests](#tests)

---

## Implemented Files

### Models & Repositories
| File | Purpose |
|---|---|
| [`Tag.java`](backend/src/main/java/cloudpage/model/Tag.java) | User-defined tag entity (`tags` table, unique `(owner_id, normalized_name)`) |
| [`ResourceTag.java`](backend/src/main/java/cloudpage/model/ResourceTag.java) | Maps a `tagId` to an owned file/folder `relativePath` (`resource_tags` table) |
| [`SavedSearch.java`](backend/src/main/java/cloudpage/model/SavedSearch.java) | Named query definition (`saved_searches` + `saved_search_tags` tables); backs both saved searches and smart folders |
| [`TagMatchMode.java`](backend/src/main/java/cloudpage/model/TagMatchMode.java) | Multi-tag matching mode: `ALL` (AND) or `ANY` (OR) |
| [`TagRepository.java`](backend/src/main/java/cloudpage/repository/TagRepository.java) | Owner-scoped JPA queries for tags |
| [`ResourceTagRepository.java`](backend/src/main/java/cloudpage/repository/ResourceTagRepository.java) | Owner-scoped JPA queries for resource-tag links |
| [`SavedSearchRepository.java`](backend/src/main/java/cloudpage/repository/SavedSearchRepository.java) | Owner-scoped JPA queries for saved searches and smart folders |

### Services & Controllers
| File | Purpose |
|---|---|
| [`TagService.java`](backend/src/main/java/cloudpage/service/TagService.java) | Tag CRUD, rename sync, assign/remove validation, path safety, and lifecycle helpers |
| [`SavedSearchService.java`](backend/src/main/java/cloudpage/service/SavedSearchService.java) | Saved search & smart folder CRUD, query evaluation, and virtual folder paging |
| [`TagController.java`](backend/src/main/java/cloudpage/controller/TagController.java) | REST endpoints under `/api/tags` |
| [`SavedSearchController.java`](backend/src/main/java/cloudpage/controller/SavedSearchController.java) | REST endpoints under `/api/saved-searches` |
| [`SmartFolderController.java`](backend/src/main/java/cloudpage/controller/SmartFolderController.java) | REST endpoints under `/api/smart-folders` |
| [`FolderService.java`](backend/src/main/java/cloudpage/service/FolderService.java) | Extended listing and search with tag filtering (`ALL`/`ANY`), `modifiedWithinDays`, and `sharedOnly` |
| [`FolderController.java`](backend/src/main/java/cloudpage/controller/FolderController.java) | Extended `/api/folders/content` and `/api/folders/search` + tag cleanup/relocation hooks |
| [`FileController.java`](backend/src/main/java/cloudpage/controller/FileController.java) | Relocates resource tags on file rename/move |
| [`TrashService.java`](backend/src/main/java/cloudpage/service/TrashService.java) | Removes resource tags when a file is moved to trash |

### DTOs
- [`TagDto.java`](backend/src/main/java/cloudpage/dto/TagDto.java), [`CreateTagRequest.java`](backend/src/main/java/cloudpage/dto/CreateTagRequest.java), [`UpdateTagRequest.java`](backend/src/main/java/cloudpage/dto/UpdateTagRequest.java)
- [`ResourceTagRequest.java`](backend/src/main/java/cloudpage/dto/ResourceTagRequest.java), [`ResourceTagsResponseDto.java`](backend/src/main/java/cloudpage/dto/ResourceTagsResponseDto.java)
- [`SavedSearchRequest.java`](backend/src/main/java/cloudpage/dto/SavedSearchRequest.java), [`SavedSearchDto.java`](backend/src/main/java/cloudpage/dto/SavedSearchDto.java), [`SmartFolderDto.java`](backend/src/main/java/cloudpage/dto/SmartFolderDto.java)
- Updated [`SearchFilter.java`](backend/src/main/java/cloudpage/dto/SearchFilter.java), [`SearchResult.java`](backend/src/main/java/cloudpage/dto/SearchResult.java), [`FolderContentItemDto.java`](backend/src/main/java/cloudpage/dto/FolderContentItemDto.java)

---

## 1. Tags API (`/api/tags`)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/tags` | Create a tag (`201 Created`, `409 Conflict` on case-insensitive duplicate) |
| `GET` | `/api/tags` | List all tags owned by the current user with `resourceCount` |
| `PATCH` | `/api/tags/{tagId}` | Rename a tag and/or update its `color` (also updates matching tag names in saved searches) |
| `DELETE` | `/api/tags/{tagId}` | Delete a tag and all its resource assignments (`204 No Content`) |
| `POST` | `/api/tags/assign` | Assign tags by `tagIds` and/or `tagNames` to a file or folder `path` |
| `POST` | `/api/tags/remove` | Remove tags by `tagIds` and/or `tagNames` from a file or folder `path` |
| `GET` | `/api/tags/resource?path=<relative-path>` | Get all tags currently assigned to a file or folder |

### Examples

**Create a tag:**
```json
POST /api/tags
{
  "name": "university",
  "color": "#2563eb"
}
```

**Assign tags to a file or folder:**
```json
POST /api/tags/assign
{
  "path": "docs/thesis.pdf",
  "tagNames": ["university", "security", "important"]
}
```

> Tag names automatically trim whitespace and strip a leading `#` (e.g. `#university` is stored as `university` and matched case-insensitively).

---

## 2. Saved Searches API (`/api/saved-searches`)

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/saved-searches` | Create a named saved search (`201 Created`) |
| `GET` | `/api/saved-searches` | List saved searches owned by the current user |
| `GET` | `/api/saved-searches/{id}` | Retrieve a single saved search definition |
| `PUT` | `/api/saved-searches/{id}` | Update saved search name or filters |
| `DELETE` | `/api/saved-searches/{id}` | Delete a saved search (`204 No Content`) |
| `GET` | `/api/saved-searches/{id}/execute?maxResults=50&minScore=60` | Run the saved search and return matching `SearchResult` items |

### Supported Filters in `SavedSearchRequest`
- `folderPath` (relative scope folder; `""` searches the user's root)
- `query` (optional filename query; can be omitted when tag/metadata filters are set)
- `tags` + `tagMatchMode` (`ALL` for `AND`, `ANY` for `OR`)
- `type` (`"file"` or `"folder"`)
- `mimeType` (prefix, e.g. `"application/pdf"`)
- `minSize` / `maxSize` (bytes)
- `modifiedWithinDays` (relative lookback window, e.g. `30` for last month)
- `modifiedAfter` / `modifiedBefore` (epoch millis)
- `sharedOnly` (`true` matches actively shared resources and excludes revoked shares)
- `sortBy` (`"relevance"`, `"name"`, `"size"`, `"lastModified"`) and `ascending`

**Example (`tag = university AND tag = security`):**
```json
POST /api/saved-searches
{
  "name": "University Security",
  "tags": ["university", "security"],
  "tagMatchMode": "ALL"
}
```

---

## 3. Smart Folders API (`/api/smart-folders`)

Smart folders are **virtual views** backed by `SavedSearch` records with `smartFolder = true`. Creating or updating a smart folder **never creates a physical folder on disk**.

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/api/smart-folders` | Create a virtual smart folder (`201 Created`) |
| `GET` | `/api/smart-folders` | List all smart folders owned by the current user |
| `GET` | `/api/smart-folders/{id}` | Get smart folder metadata and query definition |
| `PUT` | `/api/smart-folders/{id}` | Update a smart folder definition |
| `DELETE` | `/api/smart-folders/{id}` | Delete a smart folder definition (`204 No Content`) |
| `GET` | `/api/smart-folders/{id}/content?page=0&size=50&sort=name,asc` | Evaluate the smart folder query and return paged `PageResponseDto<FolderContentItemDto>` |

**Example ("PDFs from last month"):**
```json
POST /api/smart-folders
{
  "name": "PDFs from last month",
  "type": "file",
  "mimeType": "application/pdf",
  "modifiedWithinDays": 30,
  "sortBy": "lastModified",
  "ascending": false
}
```

---

## 4. Folder Listing & Search Filtering (`/api/folders`)

- **Folder Listing (`GET /api/folders/content`):**
  - Accepts optional `tags` (multi-value) and `tagMatchMode` (`ALL` or `ANY`, default `ALL`).
  - Returns matching items with their assigned `tags` populated on `FolderContentItemDto`.
- **Folder Search (`GET /api/folders/search`):**
  - Accepts `tags`, `tagMatchMode`, `modifiedWithinDays`, and `sharedOnly` alongside existing `SearchFilter` metadata (`type`, `mimeType`, `minSize`, `maxSize`, `modifiedAfter`, `modifiedBefore`, `sortBy`, `ascending`).
  - `query` is optional when at least one tag or metadata filter is provided.

---

## Authorization & Path Safety Rules

- **Owner Isolation:** Every endpoint resolves `userService.getCurrentUser()` and scopes all queries by `ownerId`. Attempting to access, rename, delete, or assign another user's tag, saved search, or smart folder returns `404 Not Found`.
- **Root Confinement:** All resource and search folder paths are validated against `user.getRootFolderPath()` via `FileUtils.validateAndResolvePathWithinRoot(...)` / `FileUtils.validatePath(...)`.
- **Restricted Paths:** Absolute paths, parent-directory traversal (`../`), `.trash` paths, and tagging the root folder itself are rejected with `400 Bad Request` (`InvalidPathException`).
- **Relative Paths Only:** Database entries and API responses store and return root-relative `/` paths (never absolute server filesystem paths).

---

## Tag Lifecycle Sync on Move & Delete

- **File moved/renamed** (`PATCH /api/files/move`): updates the `ResourceTag` path to the new relative path.
- **Folder moved/renamed** (`PATCH /api/folders`): updates the folder's `ResourceTag` path and all nested child paths under it.
- **File trashed** (`TrashService.moveToTrash`) or **Folder deleted** (`DELETE /api/folders`): removes associated `ResourceTag` links so deleted items do not leave orphaned tags.

---

## Tests

| Test Class | Coverage |
|---|---|
| [`TagServiceTest.java`](backend/src/test/java/cloudpage/service/TagServiceTest.java) | Tag creation, duplicate conflict, rename sync, delete, file/folder assignment, cross-user isolation, traversal/trash/absolute/root rejection, path relocation |
| [`SavedSearchServiceTest.java`](backend/src/test/java/cloudpage/service/SavedSearchServiceTest.java) | Saved search persistence, `tags` + `mimeType` + `modifiedWithinDays` + `sharedOnly` execution, virtual smart folders without disk directories, cross-user & traversal rejection |
| [`FolderTagFilteringTest.java`](backend/src/test/java/cloudpage/service/FolderTagFilteringTest.java) | `getFolderContentPage` and `searchInFolder` filtering by tags (`ALL` / `ANY`) |
| [`TagControllerTest.java`](backend/src/test/java/cloudpage/controller/TagControllerTest.java) | `/api/tags` HTTP endpoints & status codes (`201`, `200`, `204`, `400`, `404`, `409`) |
| [`SavedSearchAndSmartFolderControllerTest.java`](backend/src/test/java/cloudpage/controller/SavedSearchAndSmartFolderControllerTest.java) | `/api/saved-searches` and `/api/smart-folders` HTTP endpoints & responses |
| [`FolderControllerTest.java`](backend/src/test/java/cloudpage/controller/FolderControllerTest.java) | `/api/folders/content` and `/api/folders/search` tag filtering |
